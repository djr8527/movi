package ljl.bilibili.transcode.service.impl;

import cn.hutool.core.lang.UUID;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.minio.template.MinioTemplate;
import ljl.bilibili.model.dto.TranscodeDTO;
import ljl.bilibili.movicommonmq.constant.MqConstant;
import ljl.bilibili.movicommonmq.service.MqSender;
import ljl.bilibili.transcode.entity.TranscodeTask;
import ljl.bilibili.transcode.mapper.TranscodeTaskMapper;
import ljl.bilibili.transcode.service.TranscodeService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.annotation.Resource;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;

@Slf4j
@Service
public class TranscodeServiceImpl implements TranscodeService {
    @Resource
    private MinioTemplate minioTemplate;
    @Resource
    private MinioProperties minioProperties;
    @Resource
    private TranscodeTaskMapper transcodeTaskMapper;
    @Resource
    private MqSender mqSender;
    @Resource
    @Lazy //避免循环依赖
    private TranscodeService self;


    @Value("${ffmpeg-path}")
    private String ffmpegPath;

    @Value("${tmp-path:/tmp/transcode/}")
    private String tempBasePath;


    // === 活跃判断阈值（getOrCreateTranscodeTask 中，新消费者到达时判断是否避让） ===
    private static final long ACTIVE_TIME_BIG_FILE = 24 * 60;   // 大文件：24小时内视为活跃
    private static final long ACTIVE_TIME_SMALL_FILE = 10;       // 小文件：10分钟内视为活跃

    // === 僵尸清理阈值（resetDeadTask 中，补偿Job判断是否需要重置） ===
    private static final long ZOMBIE_DEADLINE_BIG_FILE_HOURS = 2;      // 大文件：超过2小时判定僵尸
    private static final long ZOMBIE_DEADLINE_SMALL_FILE_MINUTES = 30; // 小文件：超过30分钟判定僵尸

    @Override
    public TranscodeTask getOrCreateTranscodeTask(String fileMd5, String objectVideoSrc, Long fileSize, boolean isAsync) {
        TranscodeTask taskEntity = transcodeTaskMapper.selectOne(new LambdaQueryWrapper<TranscodeTask>()
                .eq(TranscodeTask::getFileMd5, fileMd5));

        if (taskEntity == null) {
            // 还没任务记录，初始化一个
            taskEntity = new TranscodeTask();
            taskEntity.setFileMd5(fileMd5);
            taskEntity.setFileSize(fileSize);
            taskEntity.setObjectSource(objectVideoSrc);
            taskEntity.setStatus(isAsync ? TranscodeStatus.WAITING_BIGFILE : TranscodeStatus.PROCESSING);

            try {
                transcodeTaskMapper.insert(taskEntity);
                log.info("初始化转码任务记录: {}", fileMd5);
                return taskEntity;
            } catch (DuplicateKeyException e) {
                // 如果 Redis 锁刚好失效，两个线程同时进来了，数据库唯一索引会报错。
                // 此时重新查一次即可
                log.warn("并发插入检测，进入复活/幂等检查流程。Md5={}", fileMd5);
                // 重新查询，准备进入下方的统一逻辑
                taskEntity = transcodeTaskMapper.selectOne(new LambdaQueryWrapper<TranscodeTask>()
                        .eq(TranscodeTask::getFileMd5, fileMd5));
            }
        }

        if (taskEntity == null) return null;

        // 幂等检查转码任务是否已经成功
        if (TranscodeStatus.SUCCESS.equals(taskEntity.getStatus())) {
            log.info("任务已转码成功，幂等跳过。Md5={}", fileMd5);
            return null;
        }

        // 僵尸任务检查
        if (TranscodeStatus.PROCESSING.equals(taskEntity.getStatus())
                || TranscodeStatus.WAITING_BIGFILE.equals(taskEntity.getStatus())
                || TranscodeStatus.PROCESSING_BIGFILE.equals(taskEntity.getStatus())) {
            long timeout = isAsync ? ACTIVE_TIME_BIG_FILE : ACTIVE_TIME_SMALL_FILE;
            if (isRecentTask(taskEntity.getUpdateTime(), timeout)) {
                log.info("任务正在处理中，当前线程避让。Md5={}", fileMd5);
                return null;
            }
        }
        // 对于fail的任务，或者僵尸任务，记录已经存在，可以重新进行处理
        taskEntity.setStatus(isAsync ? TranscodeStatus.WAITING_BIGFILE : TranscodeStatus.PROCESSING);
        taskEntity.setObjectSource(objectVideoSrc);
        taskEntity.setUpdateTime(LocalDateTime.now());//手动刷新一下任务的更新时间
        transcodeTaskMapper.updateById(taskEntity);
        log.info("重置旧任务状态为[待处理]: {}", fileMd5);
        return taskEntity;
    }

    @Override
    public boolean executeTranscode(TranscodeTask taskEntity) {
        String bucketVideoSrc = minioProperties.getBucket().getVideoSrc();
        String objectVideoSrc = taskEntity.getObjectSource();
        String fileMd5 = taskEntity.getFileMd5();

        // 路径安全校验，防止路径穿越
        validateObjectKey(objectVideoSrc);

        String workDirId = UUID.randomUUID().toString();
        //使用 Paths.get 兼容不同操作系统的路径分隔符
        File workDir = Paths.get(tempBasePath, workDirId).toFile();
        if (!workDir.exists() && !workDir.mkdirs()) {
            throw new RuntimeException("创建临时目录失败: " + workDir.getAbsolutePath());
        }

        // 处理后缀
        String suffix = objectVideoSrc.contains(".") ?
                objectVideoSrc.substring(objectVideoSrc.lastIndexOf(".")) : ".mp4";

        File sourceFile = new File(workDir, "source" + suffix);
        File outputDir = new File(workDir, "hls");
        if (!outputDir.mkdirs()) {
            throw new RuntimeException("创建输出目录失败");
        }

        // 3.从minio下载源文件
        try {
            log.info("开始下载源文件: {}", objectVideoSrc);
            try (InputStream inputStream = minioTemplate.getObject(bucketVideoSrc, objectVideoSrc);
                 FileOutputStream fos = new FileOutputStream(sourceFile)) {
                byte[] buffer = new byte[8192];
                int len;
                while ((len = inputStream.read(buffer)) != -1) {
                    fos.write(buffer, 0, len);
                }
            }

            // 计算上传的基础路径 (例如: 2025/12/17/abc.mp4 -> 2025/12/17/abc)
            // 把它提出来，给封面和HLS公用
            String baseUploadPath = objectVideoSrc.substring(0, objectVideoSrc.lastIndexOf("."));

            String bucketCover = minioProperties.getBucket().getCover(); // 目标桶
            String coverObjectName = null;

            //截取封面并上传
            try {
                log.info("开始截取封面...");
                String coverName = UUID.randomUUID() + ".jpg";
                File coverFile = new File(workDir, coverName); // 放在 workDir 里，最后会被一起删掉

                // 1. 截取封面 (提取了一个方法在下面)
                extractCover(sourceFile, coverFile);
                String tempCoverKey = baseUploadPath + "/" + coverName;
                // 2. 上传封面 (上传到同级目录下，叫 cover.jpg)
                try (FileInputStream fis = new FileInputStream(coverFile)) {
                    minioTemplate.uploadObject(
                            bucketCover, // 或者 minioProperties.getBucket().getCover()
                            tempCoverKey,
                            fis,
                            coverFile.length(),
                            "image/jpeg"
                    );
                }
                coverObjectName = tempCoverKey;//确保上传成功才会有地址
                log.info("封面上传成功: {}", coverObjectName);

            } catch (Exception e) {
                // 封面截取失败不应该阻断转码主流程，所以 catch 住只打印日志
                log.error("封面生成失败，但不影响转码流程", e);
            }

            // 4.FFmpeg 转码
            LocalDateTime startTime = LocalDateTime.now();
            doTranscode(sourceFile, outputDir);

            // 5.上传切片
            log.info("开始上传切片...");
            String bucketVideoHls = minioProperties.getBucket().getVideoHls();

            // 统计本地文件数
            long localFileCount;
            try (Stream<Path> countPaths = Files.walk(outputDir.toPath())) {
                localFileCount = countPaths.filter(Files::isRegularFile).count();
            }

            final long[] uploadedCount = {0};
            try (Stream<Path> paths = Files.walk(outputDir.toPath())) {
                paths.filter(Files::isRegularFile).forEach(path -> {
                    File file = path.toFile();
                    String objectName = baseUploadPath + "/" + file.getName();
                    try {
                        try (InputStream is = Files.newInputStream(path)) {
                            minioTemplate.uploadObject(
                                    bucketVideoHls,
                                    objectName,
                                    is,
                                    file.length(),
                                    getContentType(file.getName())
                            );
                        }
                        uploadedCount[0]++;
                    } catch (Exception e) {
                        throw new RuntimeException("上传切片失败: " + file.getName(), e);
                    }
                });
            }

            // 完整性校验
            if (uploadedCount[0] != localFileCount) {
                throw new RuntimeException("HLS 切片上传不完整: 本地=" + localFileCount + ", 已上传=" + uploadedCount[0]);
            }

            log.info("转码任务完成: {}", objectVideoSrc);
            LocalDateTime endTime = LocalDateTime.now();

            // 6.更新视频服务数据库 +  转码任务 数据库状态 SUCCESS
            String hlsObjectName = baseUploadPath + "/index.m3u8";

            // 更新转码本地task表
            Map<String, Object> metaData = new HashMap<>();//转码参数
            metaData.put("preset", "very fast");
            metaData.put("-hls_time", "10");
            metaData.put("-hls_list_size", "0");

            TranscodeTask updateTask = new TranscodeTask();
            updateTask.setId(taskEntity.getId()); // 必填
            updateTask.setObjectTarget(hlsObjectName);
            updateTask.setStartTime(startTime);
            updateTask.setFinishTime(endTime);
            updateTask.setMetaData(metaData); // 保存元数据
            updateTask.setStatus(TranscodeStatus.SUCCESS);

            TranscodeDTO dto = TranscodeDTO.builder()
                    .fileMd5(fileMd5)
                    .objectKeyTarget(hlsObjectName)
                    .objectKeyCover(coverObjectName)
                    .status(TranscodeStatus.SUCCESS)
                    .build();
            // 本地数据库提交+MQ消息发送 同时成功同时失败
            self.updateDbStatus(updateTask, dto, fileMd5);
        } catch (Exception e) {
            log.error("转码流程失败", e);
            throw new RuntimeException("转码失败", e);
        } finally {
            // 6.清理临时文件
            deleteDir(workDir);
            log.info("清理临时目录: {}", workDir.getAbsolutePath());
        }

        return true;
    }

    private void deleteDir(File dir) {
        if (dir == null || !dir.exists()) return;
        try {
            Files.walkFileTree(dir.toPath(), new java.nio.file.SimpleFileVisitor<Path>() {
                @Override
                public java.nio.file.FileVisitResult visitFile(Path file, java.nio.file.attribute.BasicFileAttributes attrs) {
                    try {
                        Files.delete(file);
                    } catch (IOException e) {
                        log.warn("删除临时文件失败: {}", file, e);
                    }
                    return java.nio.file.FileVisitResult.CONTINUE;
                }

                @Override
                public java.nio.file.FileVisitResult postVisitDirectory(Path d, IOException exc) {
                    try {
                        Files.delete(d);
                    } catch (IOException e) {
                        log.warn("删除临时目录失败: {}", d, e);
                    }
                    return java.nio.file.FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            log.error("遍历临时目录失败: {}", dir.getAbsolutePath(), e);
        }
    }

    // 辅助工具：简单判断 ContentType
    private String getContentType(String filename) {
        if (filename.endsWith(".m3u8")) return "application/x-mpegURL";
        if (filename.endsWith(".ts")) return "video/MP2T";
        return "application/octet-stream";
    }

    /**
     * 校验 objectKey 合法性，防止路径穿越攻击
     */
    private void validateObjectKey(String objectKey) {
        if (objectKey == null || objectKey.isEmpty()) {
            throw new IllegalArgumentException("objectKey 不能为空");
        }
        if (objectKey.contains("..") || objectKey.startsWith("/") || objectKey.startsWith("\\")) {
            throw new IllegalArgumentException("objectKey 包含非法字符: " + objectKey);
        }
    }

    // 使用 ffprobe + ffmpeg 截取封面，与 doTranscode 统一工具链
    private void extractCover(File source, File target) throws IOException, InterruptedException {
        // 1. 用 ffprobe 获取视频时长
        float offset = 0f;
        try {
            String ffprobePath = ffmpegPath.endsWith("ffmpeg.exe")
                    ? ffmpegPath.substring(0, ffmpegPath.length() - "ffmpeg.exe".length()) + "ffprobe.exe"
                    : ffmpegPath.substring(0, ffmpegPath.length() - "ffmpeg".length()) + "ffprobe";
            ProcessBuilder probe = new ProcessBuilder(
                ffprobePath, "-v", "error",
                "-show_entries", "format=duration",
                "-of", "default=noprint_wrappers=1:nokey=1",
                source.getAbsolutePath());
            probe.redirectErrorStream(true);
            Process p = probe.start();
            String output;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                output = r.readLine();
            }
            p.waitFor(30, java.util.concurrent.TimeUnit.SECONDS);
            if (output != null && !output.isEmpty()) {
                float duration = Float.parseFloat(output.trim());
                offset = Math.min(1.0f, duration * 0.1f);
            }
        } catch (Exception e) {
            log.warn("ffprobe 获取时长失败，使用 offset=0 截取封面", e);
        }

        // 2. 用 ffmpeg 截取封面
        List<String> commands = new ArrayList<>();
        commands.add(ffmpegPath);
        commands.add("-ss");
        commands.add(String.valueOf(offset));
        commands.add("-i");
        commands.add(source.getAbsolutePath());
        commands.add("-vframes");
        commands.add("1");
        commands.add("-vf");
        commands.add("scale=640:360:force_original_aspect_ratio=decrease,pad=640:360:(ow-iw)/2:(oh-ih)/2");
        commands.add("-y");
        commands.add(target.getAbsolutePath());

        ProcessBuilder builder = new ProcessBuilder(commands);
        builder.redirectErrorStream(true);
        Process process = builder.start();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            while (reader.readLine() != null) { /* drain */ }
        }
        boolean finished = process.waitFor(60, java.util.concurrent.TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new RuntimeException("FFmpeg 封面截取超时");
        }
        if (process.exitValue() != 0) {
            throw new RuntimeException("FFmpeg 封面截取失败, exitCode=" + process.exitValue());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateDbStatus(TranscodeTask updateTask, TranscodeDTO dto, String fileMd5) {
        log.info("数据库状态已更新: SUCCESS");
        transcodeTaskMapper.updateById(updateTask); // 执行更新
        sendTranscodeResult(dto, fileMd5);
    }

    @Override
    public List<TranscodeTask> getTranscodeTasksByStatus(TranscodeStatus status, Integer taskNum, Integer shardTotal, Integer shardIndex) {
        return transcodeTaskMapper.selectList(new LambdaQueryWrapper<TranscodeTask>()
                .eq(TranscodeTask::getStatus, status)
                .apply("MOD(id, {0}) = {1}", shardTotal, shardIndex)
                .orderByAsc(TranscodeTask::getCreateTime)
                .last("limit " + taskNum));
    }

    @Override
    public void updateTranscodeStatus(String fileMd5, TranscodeStatus status) {
        try {
            TranscodeDTO dto = TranscodeDTO.builder()
                    .fileMd5(fileMd5)
                    .status(status)
                    .build();
            mqSender.sendReliable(
                    MqConstant.ROCKETMQ_TOPIC_TRANSCODE_CALLBACK,
                    MqConstant.ROCKETMQ_TAG_TRANSCODE_STATUS_UPDATE,
                    fileMd5,
                    MqConstant.MQ_PRODUCER_RETRY_KEY_TRANSCODE_STATUS_UPDATE,
                    dto);
        } catch (Exception e) {
            log.warn("MQ通知转码状态更新失败，忽略，继续转码: fileMd5={}", fileMd5, e);
        }
    }

    /**
     * 统一更新状态方法（兼容有事务和无事务两种场景）
     */
    public void sendTranscodeResult(TranscodeDTO dto, String fileMd5) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            // 场景1：在 execute 正常流程中，等待事务提交后发送
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    doSendMq(dto, fileMd5);
                }
            });
        } else {
            // 场景2：在 onMaxRetryReached 或 单元测试中，没有事务，直接发送
            doSendMq(dto, fileMd5);
        }
    }

    // 抽取实际发送逻辑
    private void doSendMq(TranscodeDTO dto, String fileMd5) {
        try {
            mqSender.sendReliable(
                    MqConstant.ROCKETMQ_TOPIC_TRANSCODE_CALLBACK,
                    MqConstant.ROCKETMQ_TAG_TRANSCODE_CALLBACK,
                    fileMd5,
                    MqConstant.MQ_PRODUCER_RETRY_KEY_TRANSCODE_CALLBACK,
                    dto);
        } catch (Exception e) {
            log.error("严重警报：MQ发送失败，可能需要人工补偿。FileMd5={}", fileMd5, e);
        }
    }

    /**
     * 封装 FFmpeg 逻辑
     */
    private void doTranscode(File sourceFile, File outputDir) throws IOException, InterruptedException {
        List<String> commands = new ArrayList<>();
        commands.add(ffmpegPath);
        commands.add("-i");
        commands.add(sourceFile.getAbsolutePath());
        commands.add("-c:v");
        commands.add("libx264");
        commands.add("-preset");
        commands.add("veryfast");
        commands.add("-c:a");
        commands.add("aac");
        commands.add("-hls_time");
        commands.add("10");
        commands.add("-hls_list_size");
        commands.add("0");
        commands.add("-f");
        commands.add("hls");
        commands.add(new File(outputDir, "index.m3u8").getAbsolutePath());

        ProcessBuilder builder = new ProcessBuilder(commands);
        builder.redirectErrorStream(true);
        Process process = builder.start();

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                log.debug("[FFmpeg] {}", line);
            }
        }

        boolean finished = process.waitFor(2, java.util.concurrent.TimeUnit.HOURS);
        if (!finished) {
            process.destroyForcibly();
            throw new RuntimeException("FFmpeg 转码超时（超过2小时），已强制终止");
        }
        int exitCode = process.exitValue();
        if (exitCode != 0) {
            throw new RuntimeException("FFmpeg 非正常退出, Code=" + exitCode);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(List<TranscodeTask> tasks, TranscodeStatus status) {
        LocalDateTime now = LocalDateTime.now();
        for (TranscodeTask task : tasks) {
            transcodeTaskMapper.update(null, new LambdaUpdateWrapper<TranscodeTask>()
                    .eq(TranscodeTask::getFileMd5, task.getFileMd5())
                    .set(TranscodeTask::getStatus, status)
                    .set(TranscodeTask::getUpdateTime, now));
        }
    }

    @Override
    public void updateStatusWithRetryCount(TranscodeTask task, TranscodeStatus status, int retryCount) {
        transcodeTaskMapper.update(null, new LambdaUpdateWrapper<TranscodeTask>()
                .eq(TranscodeTask::getFileMd5, task.getFileMd5())
                .set(TranscodeTask::getStatus, status)
                .set(TranscodeTask::getRetryCount, retryCount)
                .set(TranscodeTask::getUpdateTime, LocalDateTime.now()));
    }

    @Override
    public int resetDeadTask() {
        LocalDateTime bigFileDeadLine = LocalDateTime.now().minusHours(ZOMBIE_DEADLINE_BIG_FILE_HOURS);
        LocalDateTime smallFileDeadLine = LocalDateTime.now().minusMinutes(ZOMBIE_DEADLINE_SMALL_FILE_MINUTES);

        // 大文件僵尸任务：PROCESSING_BIGFILE 超过 2 小时，回滚为 WAITING_BIGFILE
        int bigFileRows = transcodeTaskMapper.update(null, new LambdaUpdateWrapper<TranscodeTask>()
                .eq(TranscodeTask::getStatus, TranscodeStatus.PROCESSING_BIGFILE)
                .le(TranscodeTask::getUpdateTime, bigFileDeadLine)
                .set(TranscodeTask::getStatus, TranscodeStatus.WAITING_BIGFILE));

        // 小文件僵尸任务：PROCESSING 超过 30 分钟，标记为 FAIL 并发送失败回调
        List<TranscodeTask> smallFileDeadTasks = transcodeTaskMapper.selectList(
                new LambdaQueryWrapper<TranscodeTask>()
                        .eq(TranscodeTask::getStatus, TranscodeStatus.PROCESSING)
                        .le(TranscodeTask::getUpdateTime, smallFileDeadLine)
                        .select(TranscodeTask::getFileMd5));

        int smallFileRows = 0;
        if (!smallFileDeadTasks.isEmpty()) {
            smallFileRows = transcodeTaskMapper.update(null, new LambdaUpdateWrapper<TranscodeTask>()
                    .eq(TranscodeTask::getStatus, TranscodeStatus.PROCESSING)
                    .le(TranscodeTask::getUpdateTime, smallFileDeadLine)
                    .set(TranscodeTask::getStatus, TranscodeStatus.FAIL));

            // 发送失败回调通知 video-base
            for (TranscodeTask deadTask : smallFileDeadTasks) {
                try {
                    TranscodeDTO dto = TranscodeDTO.builder()
                            .fileMd5(deadTask.getFileMd5())
                            .status(TranscodeStatus.FAIL)
                            .build();
                    sendTranscodeResult(dto, deadTask.getFileMd5());
                } catch (Exception e) {
                    log.error("小文件僵尸任务失败回调发送异常: md5={}", deadTask.getFileMd5(), e);
                }
            }
        }

        return bigFileRows + smallFileRows;
    }

    // 辅助方法：判断是否是近期活跃的任务
    private boolean isRecentTask(LocalDateTime updateTime, long activeTime) {
        return updateTime.plusMinutes(activeTime).isAfter(LocalDateTime.now());
    }
}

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
import ljl.bilibili.transcode.client.VideoClient;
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
import ws.schild.jave.Encoder;
import ws.schild.jave.MultimediaObject;
import ws.schild.jave.encode.EncodingAttributes;
import ws.schild.jave.encode.VideoAttributes;
import ws.schild.jave.info.VideoSize;

import javax.annotation.Resource;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Stream;

@Slf4j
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
    @Resource
    private VideoClient videoClient;

    @Value("${ffmpeg-path}")
    private String ffmpegPath;

    @Value("${tmp-path:/tmp/transcode/}")
    private String tempBasePath;


    private static final long ACTIVE_TIME_BIG_FILE = 24*60;
    private static final long ACTIVE_TIME_SMALL_FILE = 10;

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

        if(taskEntity == null) return null;

        // 幂等检查转码任务是否已经成功
        if(TranscodeStatus.SUCCESS.equals(taskEntity.getStatus())){
            log.info("任务已转码成功，幂等跳过。Md5={}", fileMd5);
            return null;
        }

        // 僵尸任务检查
        if(TranscodeStatus.PROCESSING.equals(taskEntity.getStatus())
        || TranscodeStatus.WAITING_BIGFILE.equals(taskEntity.getStatus())
        || TranscodeStatus.PROCESSING_BIGFILE.equals(taskEntity.getStatus())){
            long timeout = isAsync?ACTIVE_TIME_BIG_FILE:ACTIVE_TIME_SMALL_FILE;
            if(isRecentTask(taskEntity.getUpdateTime(),timeout)){
                log.info("任务正在处理中，当前线程避让。Md5={}", fileMd5);
                return null;
            }
        }
        // 对于fail的任务，或者僵尸任务，记录已经存在，可以重新进行处理
        taskEntity.setStatus(isAsync?TranscodeStatus.WAITING_BIGFILE:TranscodeStatus.PROCESSING);
        taskEntity.setObjectSource(objectVideoSrc);
        taskEntity.setUpdateTime(LocalDateTime.now());//手动刷新一下任务的更新时间
        transcodeTaskMapper.updateById(taskEntity);
        log.info("重置旧任务状态为[待处理]: {}", fileMd5);
        return taskEntity;
    }

    @Override
    public boolean       executeTranscode(TranscodeTask taskEntity) {
        String bucketVideoSrc = minioProperties.getBucket().getVideoSrc();
        String objectVideoSrc = taskEntity.getObjectSource();
        String fileMd5 = taskEntity.getFileMd5();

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
                String tempCoverKey = baseUploadPath + "/"+coverName;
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
            String bucketVideoHls = minioProperties.getBucket().getVideoHls(); // 建议用正式桶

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
                                    file.length(), // 传入真实大小
                                    getContentType(file.getName())
                            );
                        }
                    } catch (Exception e) {
                        // 抛出异常让外层捕获，
                        // 这样 MQ 才会重试，而不是静默失败导致视频只有一半
                        throw new RuntimeException("上传切片失败: " + file.getName(), e);

                    }
                });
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
            self.updateDbStatus(updateTask,dto,fileMd5);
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
        if (dir.isDirectory()) {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) deleteDir(f);
            }
        }
        dir.delete();
    }

    // 辅助工具：简单判断 ContentType
    private String getContentType(String filename) {
        if (filename.endsWith(".m3u8")) return "application/x-mpegURL";
        if (filename.endsWith(".ts")) return "video/MP2T";
        return "application/octet-stream";
    }

    // 提取出来的截取方法 (使用 Jave)
    private void extractCover(File source, File target) throws Exception {
        MultimediaObject object = new MultimediaObject(source);
        VideoAttributes video = new VideoAttributes();
        video.setCodec("mjpeg");

        video.setSize(new VideoSize(640, 360)); // 如果需要压缩尺寸可解开
        EncodingAttributes attrs = new EncodingAttributes();
        attrs.setOutputFormat("image2");
        attrs.setOffset(1.0f); // 截取第1秒，避开黑屏
        attrs.setDuration(0.01f);
        attrs.setVideoAttributes(video);

        Encoder encoder = new Encoder();
        encoder.encode(object, target, attrs);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateDbStatus(TranscodeTask updateTask,TranscodeDTO dto,String fileMd5){
        log.info("数据库状态已更新: SUCCESS");
        transcodeTaskMapper.updateById(updateTask); // 执行更新
        sendTranscodeResult(dto,fileMd5);
    }

    @Override
    public List<TranscodeTask> getTranscodeTasksByStatus(TranscodeStatus status,Integer taskNum,Integer shardTotal,Integer shardIndex) {
        return transcodeTaskMapper.selectList(new LambdaQueryWrapper<TranscodeTask>()
                .eq(TranscodeTask::getStatus, status)
                .apply("MOD(id, {0}) = {1}",shardTotal,shardTotal)
                .orderByAsc(TranscodeTask::getCreateTime)
                .last("limit "+ taskNum));
    }

    @Override
    public void updateTranscodeStatus(String fileMd5, TranscodeStatus status) {
        // 新增 rpc 修改 file_meta表状态
        try {
            Boolean success = videoClient.updateTranscodeStatus(fileMd5, status);
            if(!success){
                log.info("标记转码中失败，可能任务已处理: {}",fileMd5);
            }
        } catch (Exception e) {
            log.warn("RPC通知转码中失败，忽略，继续转码", e);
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

        int exitCode = process.waitFor();
        if (exitCode != 0) {
            throw new RuntimeException("FFmpeg 非正常退出, Code=" + exitCode);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(List<TranscodeTask> tasks,TranscodeStatus status){
        for (TranscodeTask task : tasks) {
            transcodeTaskMapper.update(null,new LambdaUpdateWrapper<TranscodeTask>()
                    .eq(TranscodeTask::getFileMd5,task.getFileMd5())
                    .set(TranscodeTask::getStatus,status));
        }
    }

    @Override
    public int resetDeadTask() {
        // 建议：把 2小时 提取为常量或配置，方便修改
        // 建议：用 minusHours(2) 比 60*2L 可读性更好
        LocalDateTime deadLine = LocalDateTime.now().minusHours(2);

        LambdaUpdateWrapper<TranscodeTask> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(TranscodeTask::getStatus, TranscodeStatus.PROCESSING_BIGFILE)
                .le(TranscodeTask::getUpdateTime, deadLine)
                .set(TranscodeTask::getStatus, TranscodeStatus.WAITING_BIGFILE);
        // 可选：重置时更新 updateTime，让它看起来像刚进来的
        // .set(TranscodeTask::getUpdateTime, LocalDateTime.now());

        return transcodeTaskMapper.update(null, wrapper);
    }

    // 辅助方法：判断是否是近期活跃的任务
    private boolean isRecentTask(LocalDateTime updateTime,long activeTime) {
        // 例如：30分钟内更新过的，都算活跃
        return updateTime.plusMinutes(30).isAfter(LocalDateTime.now());
    }
}

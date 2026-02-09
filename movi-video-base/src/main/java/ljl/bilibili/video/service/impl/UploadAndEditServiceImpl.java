package ljl.bilibili.video.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.enums.SystemCode;
import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.exception.SystemException;
import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.minio.template.MinioTemplate;
import ljl.bilibili.minio.util.MinioUtil;
import ljl.bilibili.movicommonmq.constant.MqConstant;
import ljl.bilibili.movicommonmq.model.dto.TranscodeMessage;
import ljl.bilibili.movicommonmq.service.MqSender;
import ljl.bilibili.video.entity.FileMetaEntity;
import ljl.bilibili.video.entity.FileUploadTaskEntity;
import ljl.bilibili.video.entity.VideoInfoEntity;
import ljl.bilibili.video.mapper.FileMetaMapper;
import ljl.bilibili.video.mapper.FileUploadTaskMapper;
import ljl.bilibili.video.mapper.VideoInfoMapper;
import ljl.bilibili.video.model.enums.FileMetaExistStatus;
import ljl.bilibili.video.model.enums.SecondUploadStatus;
import ljl.bilibili.video.model.request.*;
import ljl.bilibili.video.model.response.*;
import ljl.bilibili.video.service.UploadAndEditService;
import ljl.bilibili.video.util.CommonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.annotation.Resource;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.*;

import static ljl.bilibili.enums.BusinessCode.*;
import static ljl.bilibili.enums.SystemCode.DB_UPDATE_FAIL;
import static ljl.bilibili.enums.SystemCode.MINIO_META_DATA_MISSED;
import static ljl.bilibili.video.constant.Constant.ASYNC_THRESH;
import static ljl.bilibili.video.model.enums.FileMetaExistStatus.EXISTED;
import static ljl.bilibili.video.model.enums.MultiPartUploadTaskStatus.*;

@Slf4j
@Service
public class UploadAndEditServiceImpl implements UploadAndEditService {
    @Resource
    MinioTemplate minioTemplate;
    @Resource
    FileMetaMapper fileMetaMapper;
    @Resource
    private FileUploadTaskMapper fileUploadTaskMapper;
    @Resource
    private MqSender mqSender;
    @Resource
    @Lazy
    private UploadAndEditService self;
    @Resource
    private MinioProperties minioProperties;
    @Resource
    private VideoInfoMapper videoInfoMapper;
    @Resource
    // private VideoDataMapper videoDataMapper;


    @Override
    public CheckUploadStatusResponse checkUploadStatus(CheckUploadStatusRequest request) {
        // 文件上传时，先添加物理存储记录占位，后上传分片物理数据，以保证所有的相同文件的objectkey相同
        CheckUploadStatusResponse response = new CheckUploadStatusResponse();
        // 1。查询物理存储记录是否存在
        LambdaQueryWrapper<FileMetaEntity> fileMetaQueryWrapper = new LambdaQueryWrapper<>();
        fileMetaQueryWrapper
                .eq(FileMetaEntity::getFileMd5, request.getFileMd5())
                .eq(FileMetaEntity::getFileSize, request.getFileSize());
        FileMetaEntity fileMetaEntity = fileMetaMapper.selectOne(fileMetaQueryWrapper);
        // 2.存在物理存储记录
        if (fileMetaEntity != null) {

            // 2.1 物理存储数据存在->秒传
            if (fileMetaEntity.getIsUploaded() == EXISTED) {
                response.setStatus(SecondUploadStatus.UPLOADED);
                return response;
            }

            // 2.2 物理存储数据不存在->查询task表是否存在相应记录
            LambdaQueryWrapper<FileUploadTaskEntity> fileUploadTaskQueryWrapper = new LambdaQueryWrapper<>();
            fileUploadTaskQueryWrapper
                    .eq(FileUploadTaskEntity::getUserId, request.getUserId())
                    .eq(FileUploadTaskEntity::getFileMd5, request.getFileMd5());
            FileUploadTaskEntity fileUploadTaskEntity = fileUploadTaskMapper.selectOne(fileUploadTaskQueryWrapper);
            // 2.2.1 上传过->返回已上传的分片列表
            if (fileUploadTaskEntity != null) {
                List<Integer> uploadedParts = minioTemplate.listPartsByMultiPartUpload(
                        minioProperties.getBucket().getVideoSrc(), fileMetaEntity.getObjectKeySource(), fileUploadTaskEntity.getUploadId());
                response.setStatus(SecondUploadStatus.UPLOADING);
                response.setUploadParts(uploadedParts);
                return response;
            }
        }
        // 3.不存在物理存储记录 or 存在物理记录但是用户没上传过
        response.setStatus(SecondUploadStatus.NOT_UPLOADED);
        return response;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void secondUpload(CheckUploadStatusRequest request) {
        // 1.保活 物理存储，避免被24小时gc清理掉
        LambdaUpdateWrapper<FileMetaEntity> wrapper = new LambdaUpdateWrapper<>();
        wrapper
                .set(FileMetaEntity::getUpdateTime, LocalDateTime.now())
                .eq(FileMetaEntity::getFileMd5, request.getFileMd5())
                .eq(FileMetaEntity::getFileSize, request.getFileSize());
        int updateRows = fileMetaMapper.update(null, wrapper);
        // 【核心防御】如果返回 false，说明 update 语句没有匹配到任何行
        // 意味着文件可能刚刚被定时任务删除了
        if (updateRows == 0) {
            log.warn("秒传失败，物理文件缺失: {}", request.getFileMd5());
            throw new BusinessException(FILE_NOT_FOUND, "文件已过期或不存在，请重新上传");
        }
        log.info("minio物理存储引用数已更新,文件md5:{} 用户id:{} ", request.getFileMd5(), request.getUserId());

        // 2.插入file_upload_task上传记录
        FileUploadTaskEntity task = FileUploadTaskEntity.builder()
                .userId(request.getUserId())
                .fileMd5(request.getFileMd5())
                .fileName(request.getFileName())
                .status(SUCCESS)
                .build();
        int affectedRows = fileUploadTaskMapper.insert(task);
        if (affectedRows == 0) {
            throw new SystemException(SystemCode.DB_INSERT_FAIL);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MultiPartInitTaskResponse initMultiPartUploadTask(MultiPartInitTaskRequest request) {
        // 1.开启分片上传任务，对象名为年/月/日/fileMd5.suffix 格式
        String bucketName = minioProperties.getBucket().getVideoSrc();
        String objectName = CommonUtil.getFilePath(request.getFileMd5(), request.getFileName());
        String uploadId = minioTemplate.initMultiPartUpload(
                bucketName,
                objectName,
                request.getContentType()
        );
        // 2.插入文件上传记录
        try {
            FileUploadTaskEntity taskEntity = FileUploadTaskEntity.builder()
                    .userId(request.getUserId())
                    .fileMd5(request.getFileMd5())
                    .fileName(request.getFileName())
                    .uploadId(uploadId)
                    .chunkTotal(request.getChunkTotal())
                    .chunkSize(request.getChunkSize())
                    .status(INIT)
                    .build();
            int affectedRows = fileUploadTaskMapper.insert(taskEntity);
            if (affectedRows == 0) {
                throw new SystemException(SystemCode.DB_INSERT_FAIL);
            }
            // 3.查询物理存储是否存在，不存在则插入 物理存储记录 ，将物理存储的上传 设置为 不存在
            LambdaQueryWrapper<FileMetaEntity> queryWrapper = new LambdaQueryWrapper<>();
            queryWrapper.eq(FileMetaEntity::getFileMd5, request.getFileMd5())
                    .eq(FileMetaEntity::getFileSize, request.getFileSize());
            FileMetaEntity fileMetaEntity = fileMetaMapper.selectOne(queryWrapper);
            if (fileMetaEntity == null) {
                fileMetaEntity = FileMetaEntity.builder()
                        .fileMd5(request.getFileMd5())
                        .fileSize(request.getFileSize())
                        .contentType(request.getContentType())
                        .objectKeySource(objectName)
                        .isUploaded(FileMetaExistStatus.NOT_EXISTED).build();
                affectedRows = fileMetaMapper.insertIgnore(fileMetaEntity);
                if (affectedRows == 0) {
                    log.warn("物理记录已存在，插入失败，文件file md5:{}", request.getFileMd5());
                }
            }
            // 4.返回分片任务id
            return new MultiPartInitTaskResponse(taskEntity.getId(), uploadId);
        } catch (Exception e) {
            log.error("初始化任务入库失败，正在回滚minio任务:{}", uploadId, e);
            // 如果数据库操作失败需要回滚minio业务
            try {
                minioTemplate.cancelMultiPartUpload(bucketName, objectName, uploadId);
            } catch (Exception ex) {
                log.error("minio回滚失败", ex);
            }
            throw e;// 继续抛出异常触发事务回滚
        }
    }

    @Override
    public void refreshTaskUpdateTime(Long userId, Long taskId) {
        LambdaUpdateWrapper<FileUploadTaskEntity> wrapper = new LambdaUpdateWrapper<>();
        wrapper.set(FileUploadTaskEntity::getUpdateTime, LocalDateTime.now())
                .eq(FileUploadTaskEntity::getId, taskId)
                .eq(FileUploadTaskEntity::getUserId, userId)
                .eq(FileUploadTaskEntity::getStatus, UPLOADING);
        int updateSuccess = fileUploadTaskMapper.update(null, wrapper);
        if (updateSuccess == 0) {
            log.debug("心跳保活已失效，任务已失效/已上传完成，task id:{}", taskId);
        }
    }

    @Override
    public ChunkUrlsResponse getPresignedUrls(ChunkUrlsRequest request) {
        // 查询fileMd5
        LambdaQueryWrapper<FileUploadTaskEntity> taskWrapper = new LambdaQueryWrapper<>();
        taskWrapper.eq(FileUploadTaskEntity::getUploadId, request.getUploadId())
                .eq(FileUploadTaskEntity::getUserId, request.getUserId());//TODO 测试字段userId，上线需要从UserContext中取
        FileUploadTaskEntity taskEntity = fileUploadTaskMapper.selectOne(taskWrapper);
        if (taskEntity == null) {
            throw new BusinessException(TASK_NOT_FOUND, "上传任务不存在");
        }

        if (taskEntity.getStatus() == SUCCESS) {
            return new ChunkUrlsResponse(new HashMap<>());
        }

        // 分片上传任务状态流转
        if (taskEntity.getStatus() == INIT) {
            taskEntity.setStatus(UPLOADING);
            log.info("任务状态流转: INIT -> UPLOADING, taskId={}", taskEntity.getId());
            fileUploadTaskMapper.updateById(taskEntity);
        }

        // 获取上传元数据bucketName objectName
        LambdaQueryWrapper<FileMetaEntity> metaWrapper = new LambdaQueryWrapper<>();
        metaWrapper.eq(FileMetaEntity::getFileMd5, taskEntity.getFileMd5());
        FileMetaEntity fileMetaEntity = fileMetaMapper.selectOne(metaWrapper);
        if (fileMetaEntity == null) {
            log.error("严重异常：元数据丢失！taskId={}, fileMd5={}", taskEntity.getId(), taskEntity.getFileMd5());
            throw new SystemException(MINIO_META_DATA_MISSED);
        }
        String bucketName = minioProperties.getBucket().getVideoSrc();
        String objectName = fileMetaEntity.getObjectKeySource();

        // 批量生成预签名url链接
        Map<Integer, String> urlsMap = new HashMap<>();
        List<Integer> partList = request.getPartNumberList();
        if (partList != null && !partList.isEmpty()) {
            for (Integer partNumber : partList) {
                String presignedPartUrl = minioTemplate.getPresignedPartUrl(bucketName, objectName, request.getUploadId(), partNumber);
                urlsMap.put(partNumber, presignedPartUrl);
            }
        }
        return new ChunkUrlsResponse(urlsMap);
    }

    @Override
    public void merge(String uploadId, Long userId) {
        // 根据uploadId与userId查询Task表，查出md5
        LambdaQueryWrapper<FileUploadTaskEntity> taskQWrapper = new LambdaQueryWrapper<>();
        taskQWrapper.eq(FileUploadTaskEntity::getUploadId, uploadId).eq(FileUploadTaskEntity::getUserId, userId);
        FileUploadTaskEntity taskEntity = fileUploadTaskMapper.selectOne(taskQWrapper);
        if (taskEntity == null) {
            throw new BusinessException(TASK_NOT_FOUND);
        }

        if (taskEntity.getStatus() == SUCCESS) {
            return;
        }

        // 根据md5查询meta表，查出objectName
        LambdaQueryWrapper<FileMetaEntity> metaQWrapper = new LambdaQueryWrapper<>();
        metaQWrapper.eq(FileMetaEntity::getFileMd5, taskEntity.getFileMd5());
        FileMetaEntity fileMetaEntity = fileMetaMapper.selectOne(metaQWrapper);
        if (fileMetaEntity == null) {
            log.error("严重异常：元数据丢失！taskId={}, fileMd5={}", taskEntity.getId(), taskEntity.getFileMd5());
            throw new SystemException(MINIO_META_DATA_MISSED);
        }

        String bucketName = minioProperties.getBucket().getVideoSrc();
        String objectName = fileMetaEntity.getObjectKeySource();
        if (fileMetaEntity.getIsUploaded() != EXISTED) {
            try {
                // 发起分片合并请求(内置从minio查询分片列表)
                minioTemplate.completeMultiPartUpload(bucketName, objectName, uploadId);
            } catch (Exception e) {
                log.warn("minio合并异常，进入容错检查:{}", e.getMessage());
                if (minioTemplate.ObjectExist(bucketName, objectName)) {
                    log.info("容错成功，物理记录已存在，跳过minio分片合并过程");
                } else {
                    log.error("容错失败，物理记录不存在，抛出异常回滚事务");
                    throw e;
                }
            }
        } else {
            log.info("物理记录已存在，执行秒传逻辑，清理多余UploadId: {}", uploadId);
            try {
                minioTemplate.cancelMultiPartUpload(bucketName, objectName, uploadId);
            } catch (Exception e) {
                // 吞掉异常：清理失败不要影响主流程，MinIO 会自动过期清理
                log.warn("清理多余UploadId失败 (不影响业务): {}", e.getMessage());
            }
        }

        self.updateMergeStatusAndTranscodeAsync(taskEntity, fileMetaEntity, uploadId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateMergeStatusAndTranscodeAsync(FileUploadTaskEntity taskEntity, FileMetaEntity fileMetaEntity, String uploadId) {
        // 定义一个标记，判断是否需要发送转码消息
        boolean isFirstUpload = false;

        // 修改task表任务状态
        taskEntity.setStatus(SUCCESS);
        int taskUpdateSuccess = fileUploadTaskMapper.updateById(taskEntity);
        if (taskUpdateSuccess == 0) {
            throw new SystemException(DB_UPDATE_FAIL);
        }

        // 修改meta表的上传状态，利用cas 与状态位 ，确保只有1个线程能成功修改file meta表的上传状态
        if (fileMetaEntity.getIsUploaded() != EXISTED) {
            LambdaUpdateWrapper<FileMetaEntity> updateWrapper = new LambdaUpdateWrapper<>();
            updateWrapper
                    .set(FileMetaEntity::getIsUploaded, EXISTED)
                    .set(FileMetaEntity::getTranscodingStatus, TranscodeStatus.INIT)
                    .eq(FileMetaEntity::getFileMd5, fileMetaEntity.getFileMd5())
                    .ne(FileMetaEntity::getIsUploaded, EXISTED);
            int updateRows = fileMetaMapper.update(null, updateWrapper);
            // 如果影响行数为1，说明我是第一个把状态改为成功的线程 -> 我负责发转码消息
            if (updateRows > 0) {
                isFirstUpload = true;
            }
        }

        // 保证转码的幂等性，且保证事务提交之后再进行转码操作
        if (isFirstUpload) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        sendTranscodeMessage(fileMetaEntity.getObjectKeySource(), fileMetaEntity.getFileMd5(), fileMetaEntity.getFileSize());
                    } catch (Exception e) {
                        log.error("严重警报：事务提交后发送MQ失败，可能需要人工补偿。FileMd5={}", fileMetaEntity.getFileMd5(), e);
                    }
                }
            });
        }
        // 返回操作成功
    }

    @Override
    public void publishVideoInfo(PublishOrEditVideoInfoRequest request) {
        VideoInfoEntity videoInfoEntity = new VideoInfoEntity();
        videoInfoEntity.setUserId(UserContext.getUserId());
        BeanUtil.copyProperties(request, videoInfoEntity);
        // 视频发布时，不确定视频是否转码完成
        // 1.转码先完成，由视频业务更新转码地址以及转码状态以及封面地址
        FileMetaEntity metaEntity = fileMetaMapper.selectOne(new LambdaQueryWrapper<FileMetaEntity>().eq(FileMetaEntity::getFileMd5, request.getFileMd5()));
        if (metaEntity == null) {
            throw new BusinessException(FILE_NOT_FOUND, "文件元信息不存在，请重新上传");
        }

        if (metaEntity.getTranscodingStatus().equals(TranscodeStatus.SUCCESS)) {
            String objectKeyHls = metaEntity.getObjectKeyTarget();
            videoInfoEntity.setObjectKeyHls(objectKeyHls);
            videoInfoEntity.setStatus(TranscodeStatus.SUCCESS);
            if (StrUtil.isBlank(request.getObjectKeyCover())) {
                videoInfoEntity.setObjectKeyCover(metaEntity.getObjectKeyCover());
            }
        } else {// 2.转码后完成，由转码业务更新转码地址以及转码状态（在消费者中完成）
            videoInfoEntity.setStatus(TranscodeStatus.PROCESSING);
        }
        videoInfoMapper.insert(videoInfoEntity);
    }

    @Override
    public void editVideoInfo(PublishOrEditVideoInfoRequest request) {
        VideoInfoEntity videoInfoEntity = videoInfoMapper.selectById(request.getVideoId());
        if(videoInfoEntity==null){
            throw new BusinessException(VIDEO_NOT_FOUND,"视频不存在");
        }
        if(!videoInfoEntity.getUserId().equals(UserContext.getUserId())){
            throw new BusinessException(NO_AUTH,"用户无权访问");
        }

        VideoInfoEntity updateEntity = new VideoInfoEntity();
        BeanUtil.copyProperties(request,updateEntity);
        videoInfoMapper.updateById(updateEntity);
        //todo redis删缓存
        //todo mq发送数据库变动通知
    }

    @Override
    public GetVideoInfoResponse getVideoInfo(long videoId) {
        GetVideoInfoResponse response = new GetVideoInfoResponse();
        // 签发预签名url
        // 1.查询视频id对应的视频数据
        VideoInfoEntity videoInfoEntity = videoInfoMapper.selectById(videoId);
        if(videoInfoEntity==null){
            throw new BusinessException(VIDEO_NOT_FOUND,"视频不存在");
        }
        response.setId(videoId);
        response.setCategory(videoInfoEntity.getCategory());
        response.setIntro(videoInfoEntity.getIntro());
        response.setName(videoInfoEntity.getName());

        // 2.todo 查询视频交互数据
        // VideoDataEntity videoDataEntity = videoDataMapper.selectOne(
        //         new LambdaQueryWrapper<VideoDataEntity>().eq(VideoDataEntity::getVideoId, videoId));
        // if(videoDataEntity==null){
        //     throw new BusinessException(VIDEO_NOT_FOUND,"视频不存在");
        // }
        // response.setCommentCount(videoDataEntity.getCommentCount());
        // response.setDanmakuCount(videoDataEntity.getDanmakuCount());
        // response.setCollectCount(videoDataEntity.getCollectCount());
        // response.setPlayCount(videoDataEntity.getPlayCount());
        // response.setLikeCount(videoDataEntity.getLikeCount());

        // 3.查询作者信息


        // 4.记录历史播放记录
        // 5.组装响应结果
        return null;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteVideoInfo(long videoId) {
        VideoInfoEntity videoInfoEntity = videoInfoMapper.selectById(videoId);
        if (videoInfoEntity == null) {
            throw new BusinessException(VIDEO_NOT_FOUND, "视频不存在");
        }

        if (!videoInfoEntity.getUserId().equals(UserContext.getUserId())) {
            throw new BusinessException(NO_AUTH, "用户无权访问");
        }
        videoInfoMapper.deleteById(videoId);
        // 物理引用ref-1
        fileMetaMapper.updateRefCount(videoInfoEntity.getFileMd5());
        //todo redis删缓存
        //todo mq发送数据库变动通知
    }

    @Override
    public UploadCoverResponse uploadVideoCover(UploadVideoCoverRequest request) {
        String suffix = FileUtil.getSuffix(request.getFileName());
        String objectKeyCover =CommonUtil.getFilePath(UUID.randomUUID() +"."+ suffix) ;
        String presignedUrl = MinioUtil.execute(() ->
                minioTemplate.getPresignedUrl(minioProperties.getBucket().getCover(), objectKeyCover));
        return new UploadCoverResponse(presignedUrl,objectKeyCover);
    }

    @Override
    public boolean updateTranscodeStatus(String fileMd5, TranscodeStatus status) {

        LambdaUpdateWrapper<FileMetaEntity> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper
                .eq(FileMetaEntity::getFileMd5, fileMd5)
                .eq(FileMetaEntity::getTranscodingStatus, TranscodeStatus.INIT)
                .set(FileMetaEntity::getTranscodingStatus, status);
        int rows = fileMetaMapper.update(null, updateWrapper);
        return rows > 0;
    }

    private void sendTranscodeMessage(String objectKey, String fileMd5, Long fileSize) {
        TranscodeMessage message = new TranscodeMessage();
        message.setObjectSource(objectKey);
        message.setFileMd5(fileMd5);
        message.setFileSize(fileSize);
        // 发送端消费分流
        mqSender.sendReliable(
                MqConstant.ROCKETMQ_TOPIC_TRANSCODE,
                fileSize > ASYNC_THRESH ? MqConstant.ROCKETMQ_TAG_TRANSCODE_ASYNC : MqConstant.ROCKETMQ_TAG_TRANSCODE_SYNC,
                fileMd5,
                MqConstant.MQ_PRODUCER_RETRY_KEY_TRANSCODE,
                message);
    }

    private static String getImageFormat(ImageInputStream iis) throws IOException {
        Iterator<ImageReader> imageReaders = ImageIO.getImageReaders(iis);

        if (imageReaders.hasNext()) {
            ImageReader reader = imageReaders.next();
            return reader.getFormatName();
        }
        return null;
    }
}

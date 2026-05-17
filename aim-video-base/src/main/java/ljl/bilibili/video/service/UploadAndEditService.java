package ljl.bilibili.video.service;
import ljl.bilibili.video.entity.FileMetaEntity;
import ljl.bilibili.video.entity.FileUploadTaskEntity;
import ljl.bilibili.video.model.request.*;
import ljl.bilibili.video.model.response.*;

/**
 * 视频上传与编辑服务接口
 */
public interface UploadAndEditService {

    /**
     * 检查视频上传状态
     * <p>
     * 根据 fileMd5 + fileSize 查询文件元数据和上传任务，返回：
     * UPLOADED（可秒传）、UPLOADING（断点续传，含已上传分片列表）、NOT_UPLOADED（需新建上传）
     * </p>
     */
    CheckUploadStatusResponse checkUploadStatus(Long userId, CheckUploadStatusRequest request);

    /**
     * 视频秒传
     * <p>
     * 文件物理存储已存在时跳过上传，直接关联用户。
     * 同一用户同一文件去重校验，更新 fileMeta updateTime 保活，插入 task 记录。
     * </p>
     */
    void secondUpload(Long userId, CheckUploadStatusRequest request);

    /**
     * 初始化分片上传任务
     * <p>
     * 校验 contentType 白名单，调用 MinIO 初始化分片上传获取 uploadId，
     * 创建 task 记录和 fileMeta 占位记录。数据库失败时回滚 MinIO 分片任务。
     * </p>
     */
    MultiPartInitTaskResponse initMultiPartUploadTask(Long userId, MultiPartInitTaskRequest request);

    /**
     * 上传任务心跳保活
     * <p>
     * 更新 UPLOADING 状态任务的 updateTime，防止被僵尸清理任务误清。
     * </p>
     */
    void refreshTaskUpdateTime(Long userId, Long taskId);

    /**
     * 获取分片预签名 URL
     * <p>
     * 校验任务归属后批量生成 MinIO 预签名上传 URL，首次调用触发状态流转 INIT → UPLOADING。
     * </p>
     */
    ChunkUrlsResponse getPresignedUrls(Long userId, ChunkUrlsRequest request);

    /**
     * 分片合并
     * <p>
     * 校验分片完整性后调用 MinIO 合并，CAS 更新 fileMeta 状态，
     * 首个完成的线程在事务提交后发送转码消息（按文件大小分流 sync/async tag）。
     * </p>
     */
    void merge(Long userId, String uploadId);

    /**
     * 更新合并状态并异步触发转码
     * <p>
     * 事务内更新 task 状态为 SUCCESS，CAS 更新 fileMeta 为 EXISTED，
     * 通过 TransactionSynchronization.afterCommit 发送转码 MQ 消息。
     * 由 merge 方法通过 self 代理调用以确保事务生效。
     * </p>
     */
    void updateMergeStatusAndTranscodeAsync(FileUploadTaskEntity taskEntity, FileMetaEntity fileMetaEntity, String uploadId);

    /**
     * 发布视频信息
     * <p>
     * 创建视频记录并关联 fileMeta。转码已完成则直接设置 videoUrl/coverUrl/SUCCESS，
     * 未完成则设为 PROCESSING 等待转码回调更新。
     * </p>
     */
    void publishVideoInfo(Long userId, PublishOrEditVideoInfoRequest request);

    /**
     * 编辑视频信息
     * <p>
     * 校验所有权后更新视频的标题、分区、简介、封面等字段。
     * </p>
     */
    void editVideoInfo(Long userId, PublishOrEditVideoInfoRequest request);

    /**
     * 删除视频信息
     * <p>
     * 校验所有权后删除视频记录，关联的 fileMeta refCount - 1。
     * </p>
     */
    void deleteVideoInfo(Long userId, long videoId);

    /**
     * 获取封面上传预签名 URL
     * <p>
     * 生成 MinIO objectKey（年/月/日/uuid.suffix），返回预签名 URL 供客户端直传。
     * </p>
     */
    UploadCoverResponse uploadVideoCover(UploadVideoCoverRequest request);
}

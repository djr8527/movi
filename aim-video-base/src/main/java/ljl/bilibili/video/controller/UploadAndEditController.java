package ljl.bilibili.video.controller;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.util.Result;
import ljl.bilibili.video.model.request.*;
import ljl.bilibili.video.model.response.CheckUploadStatusResponse;
import ljl.bilibili.video.model.response.ChunkUrlsResponse;
import ljl.bilibili.video.model.response.MultiPartInitTaskResponse;
import ljl.bilibili.video.model.response.UploadCoverResponse;
import ljl.bilibili.video.service.UploadAndEditService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

/**
 * 视频上传与编辑控制器
 * <p>
 * 提供视频分片上传全流程（状态检查、秒传、初始化分片、获取预签名URL、合并）
 * 以及视频信息的发布、编辑、删除和封面上传功能。
 * 所有接口通过 UserContext 获取当前登录用户 ID，传入 Service 层。
 * </p>
 */
@RestController
@RequestMapping("/api/v1/createCenter")
@Api(tags = "VideoUploadAndEdit")
@CrossOrigin(value = "*")
@Slf4j
public class UploadAndEditController {
    @Resource
    UploadAndEditService uploadAndEditService;

    /**
     * 检查视频上传状态
     * <p>
     * 根据文件 MD5 和文件大小查询上传状态：
     * - UPLOADED: 物理文件已存在，可执行秒传
     * - UPLOADING: 存在未完成的上传任务，返回已上传分片列表（支持断点续传）
     * - NOT_UPLOADED: 文件未上传过，需要初始化分片上传
     * </p>
     */
    @ApiOperation("检查视频上传状态")
    @PostMapping("/check")
    public Result<CheckUploadStatusResponse> checkUploadStatus(@Validated @RequestBody CheckUploadStatusRequest request){
        return Result.data(uploadAndEditService.checkUploadStatus(UserContext.getUserId(), request));
    }

    /**
     * 视频秒传
     * <p>
     * 当文件物理存储已存在时，跳过实际上传过程，直接关联用户与文件。
     * 同一用户对同一文件只能秒传一次（去重校验）。
     * 更新文件元数据的 updateTime 保活，防止被 GC 定时任务清理。
     * </p>
     */
    @PostMapping("/secondUpload")
    @ApiOperation("视频秒传")
    public Result<Void> secondUpload(@Validated @RequestBody CheckUploadStatusRequest request){
        uploadAndEditService.secondUpload(UserContext.getUserId(), request);
        return Result.success();
    }

    /**
     * 初始化分片上传任务
     * <p>
     * 校验视频 contentType 白名单后，调用 MinIO 初始化分片上传获取 uploadId。
     * 创建上传任务记录（状态 INIT）和文件元数据占位记录。
     * 若数据库操作失败，自动回滚 MinIO 分片任务。
     * 返回 taskId 和 uploadId 供后续分片上传使用。
     * </p>
     */
    @PostMapping("/multiPartInitTask")
    @ApiOperation("文件分片任务初始化")
    public Result<MultiPartInitTaskResponse> initMultiPartUploadTask(@Validated @RequestBody MultiPartInitTaskRequest request){
        return Result.success(uploadAndEditService.initMultiPartUploadTask(UserContext.getUserId(), request));
    }

    /**
     * 上传任务心跳保活
     * <p>
     * 客户端每 30-60 秒调用一次，更新上传任务的 updateTime。
     * 仅对状态为 UPLOADING 的任务生效，防止任务被僵尸清理定时任务误清。
     * </p>
     */
    @PostMapping("/refresh")
    @ApiOperation("心跳接口，每30-60s一次")
    public Result<Void> refresh(@Validated @RequestBody RefreshTaskRequest request){
        uploadAndEditService.refreshTaskUpdateTime(UserContext.getUserId(), request.getTaskId());
        return Result.success();
    }

    /**
     * 获取分片预签名 URL
     * <p>
     * 根据 uploadId 和分片序号列表，批量生成 MinIO 预签名上传 URL（单次最多 20 个）。
     * 首次调用时触发任务状态流转 INIT → UPLOADING。
     * 客户端拿到 URL 后直接向 MinIO 上传分片数据。
     * </p>
     */
    @PostMapping("/getPresignedUrls")
    @ApiOperation("获取分片预签名url链接")
    public Result<ChunkUrlsResponse> getPresignedUrls(@Validated @RequestBody ChunkUrlsRequest request){
        return Result.success(uploadAndEditService.getPresignedUrls(UserContext.getUserId(), request));
    }

    /**
     * 分片合并
     * <p>
     * 校验分片完整性（已上传分片数 = chunkTotal）后调用 MinIO 合并分片。
     * 合并成功后更新任务状态为 SUCCESS，通过 CAS 更新文件元数据状态为 EXISTED。
     * 首个完成合并的线程负责在事务提交后发送转码消息到 RocketMQ。
     * 按文件大小分流：>100MB 走异步转码 tag，≤100MB 走同步转码 tag。
     * </p>
     */
    @PostMapping("/merge")
    @ApiOperation("分片合并")
    public Result<Void> merge(@Validated @RequestBody ChunkMergeRequest request){
        uploadAndEditService.merge(UserContext.getUserId(), request.getUploadId());
        return Result.success();
    }

    /**
     * 视频信息发布
     * <p>
     * 创建视频信息记录，关联文件元数据。
     * 若转码已完成，直接设置 videoUrl、coverUrl 和状态 SUCCESS。
     * 若转码未完成，状态设为 PROCESSING，等待转码回调消费者异步更新。
     * </p>
     */
    @PostMapping("/publishVideoInfo")
    @ApiOperation("视频信息发布")
    public Result<Void> publishVideoInfo(@Validated @RequestBody PublishOrEditVideoInfoRequest request){
        uploadAndEditService.publishVideoInfo(UserContext.getUserId(), request);
        return Result.success();
    }

    /**
     * 获取视频封面上传预签名 URL
     * <p>
     * 根据文件名生成 MinIO objectKey（年/月/日/uuid.suffix），
     * 返回预签名 URL 供客户端直传封面图片到 MinIO。
     * 仅允许 jpg/jpeg/png/gif/webp 格式（DTO 层正则校验）。
     * </p>
     */
    @PostMapping("/uploadCover")
    @ApiOperation("视频封面上传")
    public Result<UploadCoverResponse> uploadCover(@Validated @RequestBody UploadVideoCoverRequest request){
        return Result.success( uploadAndEditService.uploadVideoCover(request));
    }

    /**
     * 删除视频信息
     * <p>
     * 校验当前用户是否为视频所有者后删除视频记录，
     * 同时将关联的文件元数据 refCount - 1。
     * </p>
     */
    @PostMapping("/deleteVideoInfo/{id}")
    @ApiOperation("视频信息删除")
    public Result<Void> deleteVideoInfo(@PathVariable long id){
        uploadAndEditService.deleteVideoInfo(UserContext.getUserId(), id);
        return Result.success();
    }

    /**
     * 修改视频信息
     * <p>
     * 校验当前用户是否为视频所有者后更新视频的标题、分区、简介、封面等信息。
     * </p>
     */
    @PostMapping("/editVideoInfo")
    @ApiOperation("视频信息修改")
    public Result<Void> editVideoInfo(@Validated @RequestBody PublishOrEditVideoInfoRequest request){
        uploadAndEditService.editVideoInfo(UserContext.getUserId(), request);
        return Result.success();
    }

}

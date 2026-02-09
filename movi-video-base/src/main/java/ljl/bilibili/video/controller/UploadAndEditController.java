package ljl.bilibili.video.controller;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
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

@RestController
@RequestMapping("/createCenter")
@Api(tags = "VideoUploadAndEdit")
@CrossOrigin(value = "*")
@Slf4j
public class UploadAndEditController {
    @Resource
    UploadAndEditService uploadAndEditService;

    @ApiOperation("检查视频上传状态")
    @PostMapping("/check")
    public Result<CheckUploadStatusResponse> checkUploadStatus(@Validated @RequestBody CheckUploadStatusRequest request){
        return Result.data(uploadAndEditService.checkUploadStatus(request));
    }

    @PostMapping("/secondUpload")
    @ApiOperation("视频秒传")
    public Result<Void> secondUpload(@Validated @RequestBody CheckUploadStatusRequest request){
        uploadAndEditService.secondUpload(request);
        return Result.success();
    }

    @PostMapping("/multiPartInitTask")
    @ApiOperation("文件分片任务初始化")
    public Result<MultiPartInitTaskResponse> initMultiPartUploadTask(@Validated @RequestBody MultiPartInitTaskRequest request){
        return Result.success(uploadAndEditService.initMultiPartUploadTask(request));
    }

    @PostMapping("/refresh")
    @ApiOperation("心跳接口，每30-60s一次")
    public Result<Void> refresh(@Validated @RequestBody RefreshTaskRequest request){
        uploadAndEditService.refreshTaskUpdateTime(request.getUserId(),request.getTaskId());
        return Result.success();
    }

    @PostMapping("/getPresignedUrls")
    @ApiOperation("获取分片预签名url链接")
    public Result<ChunkUrlsResponse> getPresignedUrls(@Validated @RequestBody ChunkUrlsRequest request){
        return Result.success(uploadAndEditService.getPresignedUrls(request));
    }


    @PostMapping("/merge")
    @ApiOperation("分片合并")
    public Result<Void> merge(@Validated @RequestBody ChunkMergeRequest request){
        uploadAndEditService.merge(request.getUploadId(), request.getUserId());
        return Result.success();
    }

    @PostMapping("/publishVideoInfo")
    @ApiOperation("视频信息发布")
    public Result<Void> publishVideoInfo(@Validated @RequestBody PublishOrEditVideoInfoRequest request){
        uploadAndEditService.publishVideoInfo(request);
        return Result.success();
    }

    @PostMapping("/uploadCover")
    @ApiOperation("视频封面上传")
    public Result<UploadCoverResponse> uploadCover(@Validated @RequestBody UploadVideoCoverRequest request){
        return Result.success( uploadAndEditService.uploadVideoCover(request));
    }

    @PostMapping("/deleteVideoInfo/{id}")
    @ApiOperation("视频信息删除")
    public Result<Void> deleteVideoInfo(@PathVariable long id){
        uploadAndEditService.deleteVideoInfo(id);
        return Result.success();
    }

    @PostMapping("/editVideoInfo")
    @ApiOperation("视频信息修改")
    public Result<Void> editVideoInfo(@Validated @RequestBody PublishOrEditVideoInfoRequest request){
        uploadAndEditService.editVideoInfo(request);
        return Result.success();
    }

    // todo 未完成，等待个人中心+视频交互模块完成
    @PostMapping("/getVideoInfo")
    @ApiOperation("视频信息查询")
    public Result<Void> getVideoInfo(@Validated @RequestBody ChunkMergeRequest request){
        uploadAndEditService.merge(request.getUploadId(), request.getUserId());
        return Result.success();
    }

}

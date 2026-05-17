package ljl.bilibili.video.controller;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import ljl.bilibili.video.model.request.QueryVideoSubmissionsRequest;
import ljl.bilibili.video.model.response.VideoSubmissionVO;
import ljl.bilibili.video.service.VideoSubmissionService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

/**
 * 视频投稿管理控制器
 * <p>
 * 提供当前登录用户的投稿列表分页查询，返回视频基本信息及播放、点赞、评论、收藏统计数据。
 * 统计数据来源于 t_mirror_video_stats 冗余表（由 video-interact 通过 MQ 同步）。
 * </p>
 */
@RestController
@RequestMapping("/api/v1/videoSubmission")
@Api(tags = "VideoSubmission")
@CrossOrigin(value = "*")
public class VideoSubmissionController {
    @Resource
    private VideoSubmissionService videoSubmissionService;

    /**
     * 查询视频投稿列表
     * <p>
     * 分页查询当前用户的投稿视频，按创建时间倒序排列。
     * 每条记录包含视频基本信息及从冗余表批量关联的播放、点赞、评论、收藏统计。
     * </p>
     */
    @PostMapping("/list")
    @ApiOperation("查询视频投稿列表")
    public Result<PageResult<VideoSubmissionVO>> list(
            @Validated @RequestBody QueryVideoSubmissionsRequest request) {
        return Result.data(videoSubmissionService.queryVideoSubmissions(
                UserContext.getUserId(), request));
    }
}

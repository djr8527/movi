package ljl.bilibili.movivideointeract.controller.bff;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.movivideointeract.model.enums.RankType;
import ljl.bilibili.movivideointeract.model.request.comment.CommentBatchQueryRequest;
import ljl.bilibili.movivideointeract.model.response.comment.CommentResponse;
import ljl.bilibili.movivideointeract.model.response.videopage.RecommendVideoResponse;
import ljl.bilibili.movivideointeract.model.response.videopage.VideoDetailResponse;
import ljl.bilibili.movivideointeract.service.comment.CommentService;
import ljl.bilibili.movivideointeract.service.videopage.VideoPageService;
import ljl.bilibili.movivideointeract.util.SecurityUtils;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

/**
 * 视频详情页信息聚合模块
 *  - 视频详情页聚合接口
 *      - 视频基本信息
 *      - 统计数据聚合（点赞/评论/收藏/播放 计数）
 *      - 用户状态(是否点赞/是否收藏/播放进度)
 *      - 作者信息(UP主信息)
 *      - 关注状态（是否关注/是否是自己）
 *  - 视频推荐接口（分页查询）
 *  - 评论详情聚合接口
 *      - 获取评论列表（分页）
 */
@RestController
@Api(tags = "视频原子交互模块")
@RequestMapping("/api/v1/details")
@CrossOrigin(value = "*")
@Slf4j
@Validated
public class VideoPageController {
    @Resource
    CommentService commentService;
    @Resource
    VideoPageService videoPageService;

    @GetMapping("/video/{videoId}")
    @ApiOperation("获取视频详情页聚合数据")
    public Result<VideoDetailResponse> getVideoDetail(@PathVariable Long videoId) {
        Long userId = SecurityUtils.getUserIdOrNull();
        VideoDetailResponse response = videoPageService.getVideoDetail(userId, videoId);
        return Result.success(response);
    }

    @GetMapping("/video/{videoId}/recommend")
    @ApiOperation("获取推荐视频列表")
    public Result<PageResult<RecommendVideoResponse>> getRecommendVideos(
            @PathVariable Long videoId,
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "10") Integer pageSize) {
        PageResult<RecommendVideoResponse> response = videoPageService.getRecommendVideos(videoId, pageNum, pageSize);
        return Result.success(response);
    }

    /**
     * 评论详情聚合（内容，时间，用户信息，回复用户信息，点赞数，评论回复数、
     * 楼中楼预览、子评论回复数）
     *  - 查询根评论列表详情
     *  - 查询楼中楼列表详情
     */
    @PostMapping("/comment/details/list")
    @ApiOperation("获取评论列表")
    public Result<PageResult<CommentResponse>> getCommentsBatch(@RequestBody @Validated CommentBatchQueryRequest request) {
        Long userId = SecurityUtils.requireUserId();
        RankType sortedType = RankType.of(request.getSortedType());
        PageResult<CommentResponse> response =
                commentService.getCommentsBatch(userId, request.getVideoId(), request.getTopId(), sortedType, request.getLastScore(),
                        request.getCursor(), request.getPageSize());
        return Result.success(response);
    }
}

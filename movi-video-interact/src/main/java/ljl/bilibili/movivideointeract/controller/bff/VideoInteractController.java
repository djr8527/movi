package ljl.bilibili.movivideointeract.controller.bff;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.request.collect.CollectVideoRequest;
import ljl.bilibili.movivideointeract.model.request.comment.CommentDeleteRequest;
import ljl.bilibili.movivideointeract.model.request.comment.CommentPublishRequest;
import ljl.bilibili.movivideointeract.model.request.like.LikeRequest;
import ljl.bilibili.movivideointeract.model.request.play.ReportViewRequest;
import ljl.bilibili.movivideointeract.model.response.collect.CollectActionResponse;
import ljl.bilibili.movivideointeract.model.response.comment.CommentPublishResponse;
import ljl.bilibili.movivideointeract.model.response.play.ReportViewResponse;
import ljl.bilibili.movivideointeract.service.collect.CollectService;
import ljl.bilibili.movivideointeract.service.comment.CommentService;
import ljl.bilibili.movivideointeract.service.like.LikeService;
import ljl.bilibili.movivideointeract.service.play.PlayService;
import ljl.bilibili.movivideointeract.util.SecurityUtils;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.validation.Valid;
import java.util.HashSet;

/**
 * 视频交互聚合模块
 * - 点赞/取消点赞
 * - 收藏/取消收藏
 * - 评论/删除评论
 * - 播放上报
 * <p>
 * 注：个人中心服务 需要实现 关注/取关
 */
@RestController
@Api(tags = "视频原子交互模块")
@RequestMapping("/api/v1/interact")
@CrossOrigin(value = "*")
@Slf4j
@Validated
public class VideoInteractController {
    @Resource
    LikeService likeService;
    @Resource
    private CollectService collectService;
    @Resource
    private PlayService playService;
    @Resource
    CommentService commentService;


    // ==================== 点赞/取消点赞 ====================

    /**
     * 点赞
     * - 视频
     * - 评论
     */
    @ApiOperation("点赞视频/评论")
    @PostMapping("/like")
    public Result<Void> like(@RequestBody @Validated LikeRequest request) {
        Long userId = SecurityUtils.requireUserId();
        BizContentType bizType = BizContentType.of(request.getBizType());
        likeService.like(userId, request.getBizId(), bizType, request.getNonce());
        return Result.success();
    }

    /**
     * 取消点赞
     * - 视频
     * - 评论
     */
    @PostMapping("/unLike")
    @ApiOperation("取消点赞视频或评论")
    public Result<Void> unLike(@RequestBody @Validated LikeRequest request) {
        Long userId = SecurityUtils.requireUserId();
        BizContentType bizType = BizContentType.of(request.getBizType());
        likeService.unLike(userId, request.getBizId(), bizType, request.getNonce());
        return Result.success();
    }


    // ==================== 收藏/取消收藏 ====================

    /**
     * 收藏视频、取消收藏视频
     * 复选框，勾选视屏所在的全部收藏夹
     */
    @ApiOperation("收藏视频")
    @PostMapping("/collect/videos/{videoId}")
    public Result<CollectActionResponse> collectVideo(
            @ApiParam(value = "视频ID", required = true) @PathVariable Long videoId,
            @RequestBody(required = true) @Valid CollectVideoRequest request) {
        Long userId = SecurityUtils.requireUserId();
        CollectActionResponse response = collectService.syncCollectVideo(
                userId,
                videoId,
                new HashSet<>(request.getFolderIds()));
        return Result.success(response);
    }

    // ==================== 发布评论/删除评论 ====================

    /**
     * 发布评论（扁平化结构）
     * - 发布根评论
     * - 发布评论回复（楼中楼）
     */
    @PostMapping("/comment/publish")
    @ApiOperation("发布评论")
    public Result<CommentPublishResponse> publishComment(@RequestBody @Validated CommentPublishRequest request) {
        Long userId = SecurityUtils.requireUserId();
        CommentPublishResponse response =
                commentService.publishComment(userId, request.getVideoId(), request.getTopId(), request.getParentId(), request.getContent());
        return Result.success(response);
    }


    /**
     * 删除评论（扁平化结构）
     * - 删除根评论
     * - 删除评论回复（楼中楼）
     */
    @PostMapping("/comment/delete")
    @ApiOperation("删除评论")
    public Result<Void> deleteComment(@RequestBody @Validated CommentDeleteRequest request) {
        Long userId = SecurityUtils.requireUserId();
        commentService.deleteComment(userId, request.getCommentId(), request.getVideoId());
        return Result.success();
    }


    // ==================== 播放上报 ====================

    /**
     * 上报播放
     * - 登录用户：记录历史 + 计数（防刷）
     * - 未登录用户：仅计数（基于IP防刷）
     */
    @ApiOperation("上报播放")
    @PostMapping("/view/report")
    public Result<ReportViewResponse> reportView(
            @RequestBody @Valid ReportViewRequest request) {
        Long userId = SecurityUtils.getUserIdOrNull();
        String clientIp = SecurityUtils.getClientIp();

        ReportViewResponse response = playService.reportView(
                userId,
                clientIp,
                request.getVideoId(),
                request.getProgress());
        return Result.success(response);
    }
}

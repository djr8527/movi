package ljl.bilibili.movivideointeract.controller.bff;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.movivideointeract.facade.CacheFacade;
import ljl.bilibili.movivideointeract.model.dto.StatsInfo;
import ljl.bilibili.movivideointeract.model.dto.UserInfoDetail;
import ljl.bilibili.movivideointeract.model.dto.VideoInfoDetail;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.movivideointeract.model.enums.RankType;
import ljl.bilibili.movivideointeract.model.request.comment.CommentBatchQueryRequest;
import ljl.bilibili.movivideointeract.model.response.comment.CommentResponse;
import ljl.bilibili.movivideointeract.model.response.play.VideoProgressResponse;
import ljl.bilibili.movivideointeract.model.response.videopage.VideoDetailResponse;
import ljl.bilibili.movivideointeract.service.comment.CommentService;
import ljl.bilibili.movivideointeract.service.play.PlayService;
import ljl.bilibili.movivideointeract.util.ContentAuthorCache;
import ljl.bilibili.movivideointeract.util.SecurityUtils;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * 视频详情页信息聚合模块
 * - 视频详情页聚合接口
 * - 视频基本信息
 * - 统计数据聚合（点赞/评论/收藏/播放 计数）
 * - 用户状态(是否点赞/是否收藏/播放进度)
 * - 作者信息(UP主信息)
 * - 关注状态（是否关注/是否是自己）
 * - 视频推荐接口（分页查询）
 * - 评论详情聚合接口
 * - 获取评论列表（分页）
 */
@RestController
@Api(tags = "视频详情聚合模块")
@RequestMapping("/api/v1/details")
@CrossOrigin(value = "*")
@Slf4j
@Validated
public class VideoPageController {
    @Resource
    private CommentService commentService;
    @Resource
    private PlayService playService;
    @Resource
    private CacheFacade cacheFacade;
    @Resource
    private ContentAuthorCache contentAuthorCache;
    @Resource(name = "bffAggregationExecutor")
    private Executor bffAggregationExecutor;

    @GetMapping("/video/{videoId}")
    @ApiOperation("获取视频详情页聚合数据")
    public Result<VideoDetailResponse> getVideoDetail(@PathVariable Long videoId) {
        Long userId = SecurityUtils.requireUserId(false);

        // Phase 1: 6 个无依赖任务并行
        // CompletableFuture<VideoInfoDetail> fVideo = CompletableFuture.supplyAsync(
        //         () -> cacheFacade.getVideoInfo(videoId), bffAggregationExecutor);
        VideoInfoDetail videoInfo = cacheFacade.getVideoInfo(videoId);
        CompletableFuture<StatsInfo> fStats = CompletableFuture.supplyAsync(
                () -> cacheFacade.getStatsSingleton(BizContentType.BIZ_VIDEO, videoId), bffAggregationExecutor);
        CompletableFuture<Boolean> fLike = CompletableFuture.supplyAsync(
                () -> cacheFacade.getInteractStatusSingleton(userId, BizContentType.BIZ_VIDEO,
                        InteractOperationType.OPERATION_LIKE, videoId), bffAggregationExecutor);
        CompletableFuture<Boolean> fCollect = CompletableFuture.supplyAsync(
                () -> cacheFacade.getInteractStatusSingleton(userId, BizContentType.BIZ_VIDEO,
                        InteractOperationType.OPERATION_COLLECT, videoId), bffAggregationExecutor);

        CompletableFuture<Long> fAuthorId = CompletableFuture.supplyAsync(
                () -> contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, videoId), bffAggregationExecutor);

        // Phase 2: 依赖 authorId，并行查用户信息和关注状态
        CompletableFuture<UserInfoDetail> fUser = null;
        CompletableFuture<Boolean> fFollow = null;
        CompletableFuture<VideoProgressResponse> fProgress = null;
        if (userId != null) {
            fUser = fAuthorId.thenApplyAsync(authorId -> {
                    UserInfoDetail info = cacheFacade.getUserInfo(authorId);
                    if (info != null) {
                        info.setUid(IdUtil.encode(info.getUserId()));
                    }
                    return info;
                }, bffAggregationExecutor);
            fFollow = fAuthorId.thenApplyAsync(
                    authorId -> cacheFacade.getRelationStatusSingleton(userId, authorId), bffAggregationExecutor);
            fProgress = fAuthorId.thenApplyAsync(
                    authorId -> playService.getProgress(userId, videoId), bffAggregationExecutor);
        }


        return Result.success(VideoDetailResponse.builder()
                // .videoInfoDetail(fVideo.join())
                .videoInfoDetail(videoInfo)
                .userInfoDetail(fUser == null ? null : fUser.join())
                .statsInfo(fStats.join())
                .isLiked(fLike.join())
                .isCollected(fCollect.join())
                .isFollow(fFollow == null ? null : fFollow.join())
                .progress(fProgress == null ? null : fProgress.join())
                .build());
    }

    /**
     * 评论详情聚合（内容，时间，用户信息，回复用户信息，点赞数，评论回复数、
     * 楼中楼预览、子评论回复数）
     * - 查询根评论列表详情
     * - 查询楼中楼列表详情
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

    // @GetMapping("/video/{videoId}/recommend")
    // @ApiOperation("获取推荐视频列表")
    // public Result<PageResult<RecommendVideoResponse>> getRecommendVideos(
    //         @PathVariable Long videoId,
    //         @RequestParam(defaultValue = "1") Integer pageNum,
    //         @RequestParam(defaultValue = "10") Integer pageSize) {
    //     PageResult<RecommendVideoResponse> response = videoPageService.getRecommendVideos(videoId, pageNum, pageSize);
    //     return Result.success(response);
    // }
}

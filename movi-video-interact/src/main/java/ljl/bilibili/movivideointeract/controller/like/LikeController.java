package ljl.bilibili.movivideointeract.controller.like;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.BizExceptionCode;
import ljl.bilibili.movivideointeract.model.request.like.LikeBatchQueryRequest;
import ljl.bilibili.movivideointeract.model.request.like.LikeRequest;
import ljl.bilibili.movivideointeract.model.request.like.LikeSingletonRequest;
import ljl.bilibili.movivideointeract.model.response.like.LikeBatchQueryResponse;
import ljl.bilibili.movivideointeract.model.response.like.LikeInfoResponse;
import ljl.bilibili.movivideointeract.service.like.LikeService;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/interact/like")
@Api(tags = "对视频和评论的点赞")
@CrossOrigin(value = "*")
@Slf4j
public class LikeController {
    @Resource
    LikeService likeService;

    // 1.点赞
    @ApiOperation("点赞视频/评论")
    @PostMapping("/like")
    public Result<Void> like(@RequestBody @Validated LikeRequest request) {
        Long userId = UserContext.getUserId();
        BizContentType bizType = BizContentType.of(request.getBizType());
        likeService.like(userId, request.getBizId(), bizType, request.getNonce());
        return Result.success();
    }

    // 2.取消点赞
    @PostMapping("/unLike")
    @ApiOperation("取消点赞视频或评论")
    public Result<Void> unLike(@RequestBody@Validated LikeRequest request) {
        Long userId = UserContext.getUserId();
        BizContentType bizType = BizContentType.of(request.getBizType());
        likeService.unLike(userId, request.getBizId(), bizType, request.getNonce());
        return Result.success();
    }

    // 3.todo 异步并行执行，同时放在聚合层实现 查看单个对象的点赞信息(点赞计数+点赞状态)
    @PostMapping("/getLikeInfo")
    @ApiOperation("查看单个对象的点赞信息")
    public Result<LikeInfoResponse> getLikeInfo(@RequestBody@Validated LikeSingletonRequest request) {
        Long userId = UserContext.getUserId();
        LikeInfoResponse response = new LikeInfoResponse();
        response.setLikeCount(likeService.getLikeInfo(userId, request.getBizId(), request.getBizType()));
        response.setLiked(likeService.getLikeStatus(userId, request.getBizId(), request.getBizType()));
        return Result.success(response);
    }

    // 4.批量查询点赞信息(点赞计数+点赞状态)
    @PostMapping("/getLikeInfoBatch")
    @ApiOperation("批量查看点赞信息")
    public Result<LikeBatchQueryResponse> getLikeInfoBatch(@Validated @RequestBody LikeBatchQueryRequest request) {
        Long userId = UserContext.getUserId();
        // 允许游客访问
        // if(userId == null){
        //     throw new BusinessException(BusinessCode.NOT_LOGIN);
        // }

        BizContentType bizType = BizContentType.of(request.getBizType());
        if (bizType == null) {
            throw new BusinessException(BizExceptionCode.MISSING_BIZ_TYPE);
        }

        Map<Long, LikeInfoResponse> map = likeService.getLikeInfoBatch(userId, bizType, request.getBizIds());
        return Result.success(new LikeBatchQueryResponse(map));
    }

    //5.查询某个用户的点赞列表
    @GetMapping("/recent_like")
    @ApiOperation("查看某个用户的点赞列表")
    public Result<List<Long>> list(@RequestParam Long userId,
                                   @RequestParam(defaultValue = "1") int page,
                                   @RequestParam(defaultValue = "10") int pageSize,
                                   @RequestParam(required = false) Long lastTime) { // 新增参数
        return Result.success(likeService.getRecentLikeIds(userId, page, pageSize, lastTime));
    }
}

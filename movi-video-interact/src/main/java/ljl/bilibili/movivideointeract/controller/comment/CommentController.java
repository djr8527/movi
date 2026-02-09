package ljl.bilibili.movivideointeract.controller.comment;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.enums.BusinessCode;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.RankType;
import ljl.bilibili.movivideointeract.model.request.comment.CommentBatchQueryRequest;
import ljl.bilibili.movivideointeract.model.request.comment.CommentCountRequest;
import ljl.bilibili.movivideointeract.model.request.comment.CommentDeleteRequest;
import ljl.bilibili.movivideointeract.model.request.comment.CommentPublishRequest;
import ljl.bilibili.movivideointeract.model.response.comment.CommentCountResponse;
import ljl.bilibili.movivideointeract.model.response.comment.CommentPublishResponse;
import ljl.bilibili.movivideointeract.model.response.comment.CommentResponse;
import ljl.bilibili.movivideointeract.service.comment.CommentService;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

@RestController
@Api(tags = "评论与回复")
@RequestMapping("/interact/comment")
@CrossOrigin(value = "*")
@Slf4j
public class CommentController {
    @Resource
    CommentService commentService;

    // 发布评论（根评论 or 楼中楼）
    @PostMapping("/publish")
    @ApiOperation("发布评论")
    public Result<CommentPublishResponse> publishComment(@RequestBody @Validated CommentPublishRequest request) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(BusinessCode.NOT_LOGIN);
        }
        CommentPublishResponse response =
                commentService.publishComment(userId, request.getVideoId(), request.getTopId(), request.getParentId(), request.getContent());
        return Result.success(response);
    }

    // 获取评论列表（根评论 or 楼中楼）
    @PostMapping("/list")
    @ApiOperation("获取评论列表")
    public Result<PageResult<CommentResponse>> getCommentsBatch(@RequestBody @Validated CommentBatchQueryRequest request) {
        Long userId = UserContext.getUserId();
        if (userId == null && request.getTopId() > 0) {//查询楼中楼需要登录
            throw new BusinessException(BusinessCode.NOT_LOGIN);
        }

        RankType sortedType = RankType.of(request.getSortedType());
        PageResult<CommentResponse> response =
                commentService.getCommentsBatch(userId, request.getVideoId(), request.getTopId(), sortedType, request.getLastScore(),
                        request.getCursor(), request.getPageSize());
        return Result.success(response);
    }

    // 获取评论统计数据
    // @PostMapping("/stats")
    // @ApiOperation("获取评论统计数据(点赞数、回复数等)")
    // public Result<PageResult<CommentCountResponse>> getCommentsStats(@RequestBody @Validated CommentCountRequest request) {
    //     Long userId = UserContext.getUserId();
    //     BizContentType bizType = BizContentType.of(request.getBizType());
    //     PageResult<CommentCountResponse> response =
    //             commentService.getCommentsStats(userId, bizType, request.getTargetIds());
    //     return Result.success(response);
    // }

    // 删除评论（用户 、版主、管理员）
    @PostMapping("/delete")
    @ApiOperation("删除评论")
    public Result<Void> deleteComment(@RequestBody @Validated CommentDeleteRequest request) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(BusinessCode.NOT_LOGIN);
        }
        commentService.deleteComment(userId, request.getCommentId(), request.getVideoId());
        return Result.success();
    }
}

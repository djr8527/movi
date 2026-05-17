package ljl.bilibili.movivideointeract.controller.admin;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.movivideointeract.model.request.admin.CommentAuditRequest;
import ljl.bilibili.movivideointeract.model.response.admin.AdminCommentVO;
import ljl.bilibili.movivideointeract.service.admin.AdminCommentService;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.validation.Valid;

@RestController
@RequestMapping("/api/v1/admin/comment")
@Slf4j
@Api(tags = "后台管理-评论审核")
public class AdminCommentController {

    @Resource
    private AdminCommentService adminCommentService;

    @ApiOperation("评论列表")
    @GetMapping("/list")
    public Result<PageResult<AdminCommentVO>> listComments(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Long videoId,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer size) {
        return Result.data(adminCommentService.listComments(status, videoId, page, size));
    }

    @ApiOperation("审核评论")
    @PostMapping("/audit")
    public Result<Void> auditComment(@Valid @RequestBody CommentAuditRequest request) {
        adminCommentService.auditComment(request);
        return Result.success();
    }

    @ApiOperation("管理员删除评论")
    @PostMapping("/delete")
    public Result<Void> deleteComment(@RequestParam Long commentId) {
        adminCommentService.deleteComment(commentId);
        return Result.success();
    }
}

package ljl.bilibili.movivideointeract.service.admin;

import ljl.bilibili.movivideointeract.model.request.admin.CommentAuditRequest;
import ljl.bilibili.movivideointeract.model.response.admin.AdminCommentVO;
import ljl.bilibili.util.PageResult;

public interface AdminCommentService {
    PageResult<AdminCommentVO> listComments(Integer status, Long videoId, Integer page, Integer size);
    void auditComment(CommentAuditRequest request);
    void deleteComment(Long commentId);
}

package ljl.bilibili.movivideointeract.model.request.admin;

import lombok.Data;

import javax.validation.constraints.NotNull;

@Data
public class CommentAuditRequest {
    @NotNull(message = "评论id不能为空")
    private Long commentId;
    @NotNull(message = "审核结果不能为空")
    private Boolean approved; // true=NORMAL(1), false=ILLEGAL(-2)
}

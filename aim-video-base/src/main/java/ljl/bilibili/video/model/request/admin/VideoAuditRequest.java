package ljl.bilibili.video.model.request.admin;

import lombok.Data;

import javax.validation.constraints.NotNull;

@Data
public class VideoAuditRequest {
    @NotNull(message = "视频id不能为空")
    private Long videoId;
    @NotNull(message = "审核结果不能为空")
    private Boolean approved;     // true=通过(status=1), false=不通过(status=-1)
    private String auditReason;   // 不通过时必填
}

package ljl.bilibili.video.model.request.admin;

import lombok.Data;

import javax.validation.constraints.NotNull;

@Data
public class VideoTakedownRequest {
    @NotNull(message = "视频id不能为空")
    private Long videoId;
    private String auditReason;
}

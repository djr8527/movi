package ljl.bilibili.video.model.response.admin;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class AdminVideoVO {
    private Long id;
    private Long userId;
    private String title;
    private String category;
    private String intro;
    private String coverUrl;
    private Integer duration;
    private Integer status;
    private String auditReason;
    private Integer transcodeStatus;
    private LocalDateTime createTime;
}

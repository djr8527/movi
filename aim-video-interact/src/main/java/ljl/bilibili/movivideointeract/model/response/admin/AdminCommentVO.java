package ljl.bilibili.movivideointeract.model.response.admin;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class AdminCommentVO {
    private Long id;
    private Long videoId;
    private String uid;
    private String nickName;
    private String avatar;
    private String content;
    private Integer status;
    private Long topId;
    private Long parentId;
    private LocalDateTime createTime;
}

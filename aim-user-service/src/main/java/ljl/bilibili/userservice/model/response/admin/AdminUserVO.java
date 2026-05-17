package ljl.bilibili.userservice.model.response.admin;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class AdminUserVO {
    private String uid;
    private String nickName;
    private String avatar;
    private String role;
    private String phoneNumber;
    private String mailNumber;
    private String banReason;
    private LocalDateTime banExpireTime;
    private LocalDateTime createTime;
    private Integer videoCount;
    private Long totalPlayCount;
}

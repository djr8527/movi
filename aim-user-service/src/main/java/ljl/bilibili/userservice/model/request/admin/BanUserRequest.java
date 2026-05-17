package ljl.bilibili.userservice.model.request.admin;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import java.time.LocalDateTime;

@Data
public class BanUserRequest {
    @NotBlank(message = "用户uid不能为空")
    private String uid;
    private String banReason;
    private LocalDateTime banExpireTime; // null=永久封禁
}

package ljl.bilibili.userservice.model.request.auth;
import ljl.bilibili.userservice.entity.User;
import lombok.Data;
import lombok.experimental.Accessors;
import org.springframework.beans.BeanUtils;

import javax.validation.constraints.NotBlank;

@Data
@Accessors(chain = true)
public class PhoneNumberLoginRequest {
    @NotBlank(message = "手机号不为空")
    private String phoneNumber;
    @NotBlank(message = "验证码不为空")
    private String captcha;
    public User toEntity() {
        User user = new User();
        BeanUtils.copyProperties(this, user);
        return user;
    }
}

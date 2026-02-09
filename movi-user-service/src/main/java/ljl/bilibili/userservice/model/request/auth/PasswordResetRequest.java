package ljl.bilibili.userservice.model.request.auth;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;
import lombok.experimental.Accessors;

import javax.validation.constraints.NotBlank;

@Data
@Accessors(chain = true)
public class PasswordResetRequest {
    @ApiModelProperty("手机号")
    private String phoneNumber;

    @ApiModelProperty("邮箱号")
    private String mailNumber;

    @NotBlank(message = "密码不能为空")
    @ApiModelProperty("新密码")
    private String password;

    @NotBlank(message = "密码再次确认不能为空")
    @ApiModelProperty("二次确认密码")
    private String confirmPassword;

    @ApiModelProperty("输入验证码")
    @NotBlank(message = "校验码不能为空")
    private String captcha;
}

package ljl.bilibili.userservice.model.request.auth;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;
import lombok.experimental.Accessors;

import javax.validation.constraints.NotBlank;

@Data
@Accessors(chain = true)
@ApiModel("密码登录请求")
public class PasswordLoginRequest {
    @ApiModelProperty("手机号/邮箱/uid")
    private String account;

    @ApiModelProperty("密码")
    @NotBlank(message = "密码不能为空")
    private String password;

    @ApiModelProperty("验证码")
    @NotBlank(message = "校验码不能为空")
    private String captcha;

    @ApiModelProperty("图片验证码标识")
    @NotBlank(message = "图片验证码唯一标识")
    private String verifyKey;
}

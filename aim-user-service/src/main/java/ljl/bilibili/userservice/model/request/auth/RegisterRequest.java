package ljl.bilibili.userservice.model.request.auth;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import ljl.bilibili.userservice.entity.User;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import javax.validation.constraints.NotBlank;

@Data
@ApiModel("注册请求")
public class RegisterRequest {
    @ApiModelProperty("手机号")
    private String phoneNumber;

    @ApiModelProperty("邮箱号")
    private String mailNumber;

    @NotBlank(message = "密码不能为空")
    @ApiModelProperty("密码")
    private String password;

    @NotBlank(message = "密码再次确认不能为空")
    @ApiModelProperty("二次确认密码")
    private String confirmPassword;

    @ApiModelProperty("用户昵称")
    private String nickName;

    @ApiModelProperty("输入验证码")
    @NotBlank(message = "校验码不能为空")
    private String captcha;

    public User toEntity(){
        User user =new User();
        BeanUtils.copyProperties(this, user);
        return user;
    }
}

package ljl.bilibili.userservice.model.response.auth;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Builder;
import lombok.Data;

@Data
@ApiModel("图形验证码响应")
@Builder
public class CaptchaResponse {

    @ApiModelProperty("验证码唯一标识 (登录时需传回)")
    private String verifyKey;

    @ApiModelProperty("验证码图片Base64字符串")
    private String base64Img;
}

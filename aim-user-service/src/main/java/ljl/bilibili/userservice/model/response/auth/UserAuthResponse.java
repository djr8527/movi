package ljl.bilibili.userservice.model.response.auth;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Builder;
import lombok.Data;

@Data
@ApiModel("注册响应结果")
@Builder
public class UserAuthResponse {
    @ApiModelProperty("注册生成的uid")
    private String uid;
    @ApiModelProperty("注册生成的昵称")
    private String nickName;
    @ApiModelProperty("注册生成的默认头像")
    private String avatar;
}

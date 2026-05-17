package ljl.bilibili.userservice.model.request.self_center;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.time.LocalDate;

/**
 * 更新个人资料请求：前端传全字段，后端按全字段覆盖更新。
 */
@Data
public class UpdateUserInfoRequest {

    @ApiModelProperty("昵称")
    private String nickName;

    @ApiModelProperty("头像在 minio 中的 object key")
    private String avatar;

    @ApiModelProperty("背景在 minio 中的 object key")
    private String background;

    @ApiModelProperty("个人简介")
    private String intro;

    @ApiModelProperty("性别: 0未知, 1男, 2女")
    private Integer gender;

    @ApiModelProperty("生日")
    private LocalDate birth;
}

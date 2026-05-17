package ljl.bilibili.userservice.model.response.follow;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

@Data
@ApiModel("关注状态响应")
public class FollowStatResponse {
    @ApiModelProperty("用户uid")
    private String uid;
    @ApiModelProperty("关注数量")
    private Long idolCount;
    @ApiModelProperty("粉丝数量")
    private Long fansCount;
}

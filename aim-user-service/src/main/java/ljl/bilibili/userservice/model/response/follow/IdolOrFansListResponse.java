package ljl.bilibili.userservice.model.response.follow;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

@Data
@Accessors(chain = true)
public class IdolOrFansListResponse {
    @ApiModelProperty("用户昵称")
    private String nickName;
    @ApiModelProperty("用户id")
    private String userId;
    @ApiModelProperty("头像")
    private String avatar;
    @ApiModelProperty("简介")
    private String intro;
    @ApiModelProperty("粉丝数")
    private long fansCount;
    @ApiModelProperty("关注数")
    private long idolCount;
    @ApiModelProperty("是否关注")
    @JsonProperty("isFollow")
    private boolean isFollow;
    @ApiModelProperty("创建时间")
    private LocalDateTime createTime;
}

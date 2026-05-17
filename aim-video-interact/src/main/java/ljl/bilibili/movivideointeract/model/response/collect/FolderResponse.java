package ljl.bilibili.movivideointeract.model.response.collect;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

/**
 * 收藏夹响应
 */
@Data
@Accessors(chain = true)
@ApiModel(description = "收藏夹响应")
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FolderResponse {

    @ApiModelProperty(value = "收藏夹ID")
    private Long id;

    @ApiModelProperty(value = "收藏夹名称")
    private String name;

    @ApiModelProperty(value = "是否为默认收藏夹")
    private Boolean isDefault;

    @ApiModelProperty(value = "可见性：1=仅自己可见，2=可公开展示")
    private Integer visibility;

    @ApiModelProperty(value = "收藏夹内视频数量")
    private Integer videoCount;

    @ApiModelProperty(value = "用户是否收藏")
    private Boolean isCollect;
}






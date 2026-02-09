package ljl.bilibili.movivideointeract.model.response.collect;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

/**
 * 收藏/取消收藏操作响应
 */
@Data
@Accessors(chain = true)
@ApiModel(description = "收藏/取消收藏操作响应")
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CollectActionResponse {

    @ApiModelProperty(value = "视频ID")
    private Long videoId;

    @ApiModelProperty(value = "是否已收藏")
    private Boolean favorited;

    @ApiModelProperty(value = "收藏时间，格式：yyyy-MM-dd HH:mm:ss")
    private String favoritedAt;
}






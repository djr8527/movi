package ljl.bilibili.movivideointeract.model.response.collect;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

/**
 * 收藏夹内视频响应
 */
@Data
@Accessors(chain = true)
@ApiModel(description = "收藏夹内视频响应")
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FolderVideoResponse {

    @ApiModelProperty(value = "视频ID")
    private Long videoId;

    @ApiModelProperty(value = "视频标题")
    private String title;

    @ApiModelProperty(value = "视频封面地址")
    private String coverUrl;

    @ApiModelProperty(value = "视频时长（秒）")
    private Integer duration;

    @ApiModelProperty(value = "收藏时间，格式：yyyy-MM-dd HH:mm:ss")
    private String favoritedAt;

    @ApiModelProperty(value = "所属收藏夹ID")
    private Long folderId;

    @ApiModelProperty(value = "所属收藏夹名称")
    private String folderName;

    @ApiModelProperty(value = "该收藏夹下当前收藏视频总数")
    private Integer folderVideoCount;
}






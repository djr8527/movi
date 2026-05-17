package ljl.bilibili.movivideointeract.model.request.comment;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotNull;

@Data
@ApiModel("评论列表查询请求")
public class CommentBatchQueryRequest {

    @NotNull(message = "视频id不能为空")
    @ApiModelProperty("视频id")
    private Long videoId;

    @ApiModelProperty("根评论id，0-查询根评论列表，>0查询子评论列表")
    @NotNull(message = "根评论id不能为空")
    private Long topId;

    @ApiModelProperty("排序类型，0-按时间排序(最新)，1-按热度排序")
    @NotNull(message = "排序类型不能为空")
    private Integer sortedType;

    @ApiModelProperty("列表大小")
    @NotNull(message = "列表大小不能为空")
    private Integer pageSize;

    @ApiModelProperty("最新榜分页游标，第一页null or 0")
    private Long cursor;

    @ApiModelProperty("热度榜游标，第一页null or 0")
    private Double lastScore;
}

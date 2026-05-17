package ljl.bilibili.search.model.request;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotNull;

/**
 * 更新排序请求
 */
@Data
@ApiModel(description = "更新排序请求")
public class UpdateSortRequest {

    @ApiModelProperty(value = "轮播视频ID", required = true, example = "1")
    @NotNull(message = "ID不能为空")
    private Long id;

    @ApiModelProperty(value = "排序顺序", required = true, example = "1")
    @NotNull(message = "排序顺序不能为空")
    private Integer sortOrder;
}

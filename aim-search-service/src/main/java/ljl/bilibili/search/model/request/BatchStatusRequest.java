package ljl.bilibili.search.model.request;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;
import java.util.List;

/**
 * 批量修改状态请求
 */
@Data
@ApiModel(description = "批量修改状态请求")
public class BatchStatusRequest {

    @ApiModelProperty(value = "轮播视频ID列表", required = true)
    @NotEmpty(message = "ID列表不能为空")
    private List<Long> ids;

    @ApiModelProperty(value = "状态：0=禁用，1=启用", required = true, example = "1")
    @NotNull(message = "状态不能为空")
    private Integer status;
}

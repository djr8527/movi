package ljl.bilibili.movivideointeract.model.request.collect;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;

/**
 * 查询收藏列表请求
 */
@Data
@ApiModel(description = "查询收藏列表请求")
public class QueryCollectListRequest {

    @ApiModelProperty(value = "页码，默认1", required = false, example = "1")
    @Min(value = 1, message = "页码最小为1")
    private Integer pageNum = 1;

    @ApiModelProperty(value = "每页条数，默认20，最大100", required = false, example = "20")
    @Min(value = 1, message = "每页条数最小为1")
    @Max(value = 100, message = "每页条数最大为100")
    private Integer pageSize = 20;
}






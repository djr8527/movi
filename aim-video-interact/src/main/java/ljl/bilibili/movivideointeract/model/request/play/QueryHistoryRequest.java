package ljl.bilibili.movivideointeract.model.request.play;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;

/**
 * 查询历史记录请求
 */
@Data
@ApiModel(description = "查询历史记录请求")
public class QueryHistoryRequest {

    @Min(value = 1, message = "页码最小为1")
    @ApiModelProperty(value = "页码，默认1", example = "1")
    private Integer pageNum = 1;

    @Min(value = 1, message = "每页条数最小为1")
    @Max(value = 100, message = "每页条数最大为100")
    @ApiModelProperty(value = "每页条数，默认20", example = "20")
    private Integer pageSize = 20;

    @ApiModelProperty(value = "是否首页", example = "否")
    @NotNull(message = "首页选项不能空")
    private Boolean isHome = false;
}


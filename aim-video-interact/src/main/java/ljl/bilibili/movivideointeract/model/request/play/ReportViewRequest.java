package ljl.bilibili.movivideointeract.model.request.play;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;

/**
 * 上报播放请求
 */
@Data
@ApiModel(description = "上报播放请求")
public class ReportViewRequest {

    @NotNull(message = "视频ID不能为空")
    @Min(value = 1, message = "视频ID必须大于0")
    @ApiModelProperty(value = "视频ID", required = true, example = "10001")
    private Long videoId;

    @Min(value = 0, message = "观看进度不能为负数")
    @ApiModelProperty(value = "观看进度（秒）", example = "120")
    private Integer progress;
}


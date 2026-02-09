package ljl.bilibili.movivideointeract.model.response.play;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 上报播放响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ApiModel(description = "上报播放响应")
public class ReportViewResponse {

    @ApiModelProperty(value = "是否计入有效播放（false表示被防刷拦截）", example = "true")
    private Boolean counted;
}


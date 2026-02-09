package ljl.bilibili.movivideointeract.model.response.play;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 删除历史记录响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ApiModel(description = "删除历史记录响应")
public class DeleteHistoryResponse {

    @ApiModelProperty(value = "是否删除成功（记录不存在也返回true，保证幂等性）", example = "true")
    private Boolean deleted;
}


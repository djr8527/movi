package ljl.bilibili.movivideointeract.model.response.play;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 清空历史记录响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ApiModel(description = "清空历史记录响应")
public class ClearHistoryResponse {

    @ApiModelProperty(value = "删除的记录数量", example = "50")
    private Integer deletedCount;
}


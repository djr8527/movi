package ljl.bilibili.movivideointeract.model.request.collect;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotNull;

/**
 * 移动收藏到指定收藏夹请求
 */
@Data
@ApiModel(description = "移动收藏到指定收藏夹请求")
public class MoveCollectRequest {

    @ApiModelProperty(value = "源收藏夹ID", required = true)
    @NotNull(message = "源收藏夹ID不能为空")
    private Long sourceFolderId;

    @ApiModelProperty(value = "目标收藏夹ID", required = true)
    @NotNull(message = "目标收藏夹ID不能为空")
    private Long targetFolderId;
}






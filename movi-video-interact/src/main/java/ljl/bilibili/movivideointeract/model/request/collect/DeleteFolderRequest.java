package ljl.bilibili.movivideointeract.model.request.collect;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotNull;

/**
 * 删除收藏夹请求
 */
@Data
@ApiModel(description = "删除收藏夹请求")
public class DeleteFolderRequest {

    @ApiModelProperty(value = "收藏夹ID", required = true)
    @NotNull(message = "收藏夹ID不能为空")
    private Long folderId;
}






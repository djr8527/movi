package ljl.bilibili.movivideointeract.model.request.collect;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;

/**
 * 重命名收藏夹请求
 */
@Data
@ApiModel(description = "重命名收藏夹请求")
public class RenameFolderRequest {

    @ApiModelProperty(value = "收藏夹ID", required = true)
    @NotNull(message = "收藏夹ID不能为空")
    private Long folderId;

    @ApiModelProperty(value = "新的收藏夹名称", required = true, example = "学习资料")
    @NotBlank(message = "收藏夹名称不能为空")
    @Size(min = 1, max = 64, message = "收藏夹名称长度应在1-64个字符之间")
    private String name;
}






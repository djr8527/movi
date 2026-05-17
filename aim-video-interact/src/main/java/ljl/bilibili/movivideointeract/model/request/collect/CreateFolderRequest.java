package ljl.bilibili.movivideointeract.model.request.collect;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

/**
 * 新建收藏夹请求
 */
@Data
@ApiModel(description = "新建收藏夹请求")
public class CreateFolderRequest {

    @ApiModelProperty(value = "收藏夹名称", required = true, example = "我的收藏")
    @NotBlank(message = "收藏夹名称不能为空")
    @Size(min = 1, max = 64, message = "收藏夹名称长度应在1-64个字符之间")
    private String name;
}






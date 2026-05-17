package ljl.bilibili.userservice.model.request.self_center;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;

@Data
@ApiModel("图片上传请求（头像/背景）")
public class UploadImageRequest {

    @ApiModelProperty("文件名，支持 jpg/jpeg/png/gif/webp")
    @NotBlank(message = "文件名不能为空")
    @Pattern(regexp = "^[^/\\\\:*?\"<>|]+\\.(jpg|jpeg|png|gif|webp)$",
            message = "仅支持 jpg/jpeg/png/gif/webp 格式")
    private String fileName;
}

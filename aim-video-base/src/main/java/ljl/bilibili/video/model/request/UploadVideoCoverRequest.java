package ljl.bilibili.video.model.request;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;

@Data
@ApiModel("视频封面上传请求")
public class UploadVideoCoverRequest {
    @ApiModelProperty("文件名")
    @NotBlank
    @Pattern(regexp = "^[^/\\\\:*?\"<>|]+\\.(jpg|jpeg|png|gif|webp)$",
            message = "封面仅支持 jpg/jpeg/png/gif/webp 格式")
    private String fileName;
}

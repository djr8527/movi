package ljl.bilibili.video.model.request;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotBlank;

@Data
@ApiModel("视频封面上传请求")
public class UploadVideoCoverRequest {
    @ApiModelProperty("文件名")
    @NotBlank
    private String fileName;
}

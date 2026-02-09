package ljl.bilibili.video.model.response;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@ApiModel("视频封面上传响应")
@AllArgsConstructor
@NoArgsConstructor
public class UploadCoverResponse {
    @ApiModelProperty("预签名url，前端直传")
    private String presignedUrl;
    @ApiModelProperty("封面在minio上的地址")
    private String objectKeyCover;
}

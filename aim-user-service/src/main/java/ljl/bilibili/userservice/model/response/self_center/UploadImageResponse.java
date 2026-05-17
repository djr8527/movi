package ljl.bilibili.userservice.model.response.self_center;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@ApiModel("图片上传响应（头像/背景）")
@AllArgsConstructor
@NoArgsConstructor
public class UploadImageResponse {

    @ApiModelProperty("预签名上传URL，前端 PUT 直传 MinIO")
    private String presignedUrl;

    @ApiModelProperty("图片在 MinIO 中的 object key，更新资料时作为 avatar/background 传入")
    private String objectKey;
}

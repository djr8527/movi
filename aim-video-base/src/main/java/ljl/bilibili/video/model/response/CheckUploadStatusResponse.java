package ljl.bilibili.video.model.response;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import ljl.bilibili.video.model.enums.SecondUploadStatus;
import lombok.Data;

import java.util.List;

@Data
@ApiModel("文件秒传/文件上传状态检查响应")
public class CheckUploadStatusResponse {
    @ApiModelProperty(value = "文件上传状态，0-未上传，1-已上传（上传完成），2-已上传（未上传完成）",required = true)
    private SecondUploadStatus status;
    @ApiModelProperty(value = "已上传的分片列表")
    private List<Integer> uploadParts;
}

package ljl.bilibili.video.model.response;


import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@ApiModel("分片任务初始化响应")
@AllArgsConstructor
public class MultiPartInitTaskResponse {
    @ApiModelProperty("(数据库)任务记录Id")
    private Long taskId;
    @ApiModelProperty("(minio)分片任务id")
    private String uploadId;
}

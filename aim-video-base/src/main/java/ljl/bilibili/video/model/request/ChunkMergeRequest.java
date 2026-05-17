package ljl.bilibili.video.model.request;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotBlank;

@Data
public class ChunkMergeRequest {
    @ApiModelProperty("分片任务id")
    @NotBlank(message = "分片任务id不能为空")
    private String uploadId;

}

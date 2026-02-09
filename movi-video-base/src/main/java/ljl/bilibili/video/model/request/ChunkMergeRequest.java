package ljl.bilibili.video.model.request;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotNull;

@Data
public class ChunkMergeRequest {
    @ApiModelProperty("分片任务id")
    @NotNull(message = "分片任务id不能为空")
    private String uploadId;

    @ApiModelProperty("用户id")
    @NotNull(message = "用户id不能为空")
    private Long userId;
}

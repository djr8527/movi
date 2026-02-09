package ljl.bilibili.video.model.request;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.util.List;

@Data
@ApiModel("分片预签名url请求")
public class ChunkUrlsRequest {
    @NotBlank(message = "分片任务id不能为空")
    @ApiModelProperty("分片任务id")
    private String uploadId;

    @ApiModelProperty("分片序号列表")
    @NotEmpty(message = "分片序号列表不能为空")
    @Size(max = 20)
    private List<Integer> partNumberList;

    // TODO 测试字段，上线需从UserContext中取出用户id
    @NotNull(message = "用户id不为空")
    @ApiModelProperty("用户id")
    private Long userId;
}

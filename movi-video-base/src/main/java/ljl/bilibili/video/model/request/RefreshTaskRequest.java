package ljl.bilibili.video.model.request;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotNull;


@Data
@ApiModel("刷新任务请求")
public class RefreshTaskRequest {
    @NotNull(message = "任务id不为空")
    @ApiModelProperty("任务id")
    private Long taskId;
    @NotNull(message = "用户id不为空")
    @ApiModelProperty("用户id")
    private Long userId;
}

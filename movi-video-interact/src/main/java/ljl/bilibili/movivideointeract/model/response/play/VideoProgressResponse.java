package ljl.bilibili.movivideointeract.model.response.play;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 获取观看进度响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ApiModel(description = "获取观看进度响应")
public class VideoProgressResponse {

    @ApiModelProperty(value = "视频ID", example = "10001")
    private Long videoId;

    @ApiModelProperty(value = "观看进度（秒），无记录时返回0", example = "120")
    private Integer progress;

    @ApiModelProperty(value = "是否有历史记录", example = "true")
    private Boolean hasHistory;
}


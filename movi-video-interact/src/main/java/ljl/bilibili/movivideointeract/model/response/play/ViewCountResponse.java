package ljl.bilibili.movivideointeract.model.response.play;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 获取视频播放量响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ApiModel(description = "获取视频播放量响应")
public class ViewCountResponse {

    @ApiModelProperty(value = "视频ID", example = "10001")
    private Long videoId;

    @ApiModelProperty(value = "播放量", example = "12345")
    private Long viewCount;
}


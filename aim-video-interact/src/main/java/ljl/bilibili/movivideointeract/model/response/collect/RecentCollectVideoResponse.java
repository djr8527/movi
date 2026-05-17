package ljl.bilibili.movivideointeract.model.response.collect;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 最近收藏视频响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ApiModel(description = "最近收藏视频响应")
public class RecentCollectVideoResponse {

    @ApiModelProperty(value = "视频ID", example = "10001")
    private Long videoId;

    @ApiModelProperty(value = "视频标题", example = "Java 入门教程")
    private String videoTitle;

    @ApiModelProperty(value = "视频封面URL", example = "https://cdn.example.com/cover/10001.jpg")
    private String videoCover;

    @ApiModelProperty(value = "视频时长(秒)", example = "750")
    private Integer length;

    @ApiModelProperty(value = "作者名", example = "张三")
    private String authorName;

    @ApiModelProperty(value = "视频状态：0=失效，1=有效", example = "1")
    private Integer status;

    @ApiModelProperty(value = "收藏时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime collectTime;
}

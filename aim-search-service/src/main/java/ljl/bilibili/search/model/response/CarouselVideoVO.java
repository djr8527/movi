package ljl.bilibili.search.model.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 轮播视频响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ApiModel(description = "轮播视频响应")
public class CarouselVideoVO {

    @ApiModelProperty(value = "轮播记录ID", example = "1")
    private Long id;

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

    @ApiModelProperty(value = "播放量", example = "1000")
    private Long playCount;

    @ApiModelProperty(value = "点赞量", example = "100")
    private Long likeCount;

    @ApiModelProperty(value = "排序顺序", example = "1")
    private Integer sortOrder;

    @ApiModelProperty(value = "状态：0=禁用，1=启用", example = "1")
    private Integer status;

    @ApiModelProperty(value = "开始时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime startTime;

    @ApiModelProperty(value = "结束时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime endTime;

    @ApiModelProperty(value = "创建时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime createTime;

    @ApiModelProperty(value = "更新时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime updateTime;
}

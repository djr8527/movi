package ljl.bilibili.video.model.request;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import ljl.bilibili.video.model.enums.VideoCategoryEnum;
import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

@Data
@ApiModel("视频信息发布/编辑请求")
public class PublishOrEditVideoInfoRequest {
    @ApiModelProperty("视频id")
    private Long videoId;
    @ApiModelProperty("视频文件fileMd5,用于后续查询转码状态")
    private String fileMd5;
    @NotBlank
    @ApiModelProperty("视频名称")
    private String name;
    @NotNull
    @ApiModelProperty("视频分区")
    private VideoCategoryEnum category;
    @NotBlank
    @ApiModelProperty("视频介绍")
    private String intro;
    @NotBlank
    @ApiModelProperty("视频转码地址路径")
    private String objectKeyHls;
    @NotBlank
    @ApiModelProperty("视频封面路径")
    private String objectKeyCover;
    @NotBlank
    @ApiModelProperty("视频时长")
    private String length;
}

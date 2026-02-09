package ljl.bilibili.video.model.request;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

@Data
@ApiModel("文件上传状态检查请求")
public class CheckUploadStatusRequest {
    @NotBlank(message = "文件名不能为空")
    @ApiModelProperty(value = "文件名",required = true)
    private String fileName;

    @NotBlank(message = "文件校验值MD5不能为空")
    @ApiModelProperty(value = "文件唯一标识符MD5校验值",required = true)
    private String fileMd5;

    @NotBlank(message = "文件类型不为空")
    @ApiModelProperty("文件类型")
    private String contentType;

    @NotNull(message = "文件大小不能为空")
    @ApiModelProperty(value = "文件大小",required = true)
    private Long fileSize;

    @NotNull(message = "用户id不能为空")
    @ApiModelProperty(value = "用户id",required = true)
    private Long userId;
}

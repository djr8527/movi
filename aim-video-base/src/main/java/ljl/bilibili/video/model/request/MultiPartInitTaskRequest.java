package ljl.bilibili.video.model.request;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.*;

@Data
@ApiModel("分片任务初始化请求")
public class MultiPartInitTaskRequest {
    @NotBlank(message = "文件校验值md5不为空")
    @ApiModelProperty("文件校验值md5")
    private String fileMd5;
    @NotBlank(message = "文件类型不为空")
    @ApiModelProperty("文件类型")
    private String contentType;
    @NotBlank(message = "文件名不为空")
    @ApiModelProperty("文件名(原始名)")
    private String fileName;
    @NotNull(message = "分片总数不为空")
    @Min(value = 1, message = "分片总数必须大于0")
    @Max(value = 10000, message = "分片总数不能超过10000")
    @ApiModelProperty("分片总数")
    private Integer chunkTotal;
    @NotNull(message = "分片大小不为空")
    @Min(value = 5242880, message = "分片大小必须大于或等于 5MB")
    @ApiModelProperty("分片大小")
    private Integer chunkSize;
    @NotNull(message = "文件大小不为空")
    @Max(value = 10737418240L, message = "文件大小不能超过10GB")
    @ApiModelProperty("文件大小")
    private Long fileSize;
}

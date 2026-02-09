package ljl.bilibili.movivideointeract.model.request.comment;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;
import org.hibernate.validator.constraints.Length;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

@Data
@ApiModel("发布评论请求")
public class CommentPublishRequest {
    @NotNull
    @ApiModelProperty("视频id")
    private Long videoId;
    @ApiModelProperty("根评论id")
    private Long topId=0L;
    @ApiModelProperty("父评论id")
    private Long parentId=0L;
    @NotBlank
    @Length(min = 1, max = 500, message = "评论字数限制在500字以内")
    @ApiModelProperty("评论内容")
    private String content;
}

package ljl.bilibili.movivideointeract.model.request.comment;

import io.swagger.annotations.ApiModel;
import lombok.Data;

import javax.validation.constraints.NotNull;

@Data
@ApiModel("评论删除请求")
public class CommentDeleteRequest {
    @NotNull
    private Long commentId;

    // 冗余 videoId 方便路由分片 (如果分库分表键是 videoId)
    private Long videoId;
}

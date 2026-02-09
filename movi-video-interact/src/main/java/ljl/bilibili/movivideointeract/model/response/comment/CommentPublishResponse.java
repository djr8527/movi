package ljl.bilibili.movivideointeract.model.response.comment;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class CommentPublishResponse {
    /**
     * 发布评论的评论id
     */
    private Long commentId;
}

package ljl.bilibili.movivideointeract.model.response.comment;

import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import lombok.Data;

@Data
public class CommentCountResponse {
    private BizContentType bizType;
    private Long targetId;
    private Long likeCount;
    private Long replyCount;
}

package ljl.bilibili.movivideointeract.model.dto;

import ljl.bilibili.movivideointeract.model.response.comment.CommentResponse;
import lombok.Data;

import java.util.List;

@Data
public class TopReplyInfo {
    private Long replyCount;
    private List<CommentResponse> replyComments;
}

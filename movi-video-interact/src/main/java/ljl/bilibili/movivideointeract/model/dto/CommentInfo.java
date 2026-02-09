package ljl.bilibili.movivideointeract.model.dto;

import lombok.Data;

@Data
public class CommentInfo {
    private Long replyCount;//回复计数
    private Long likeCount;//点赞计数
    private boolean isLiked;//是否点赞
    private boolean isAuthor;//是否是评论作者
}

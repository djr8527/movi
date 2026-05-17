package ljl.bilibili.movivideointeract.model.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
public class CommentInfo {
    private Long replyCount;//回复计数
    private Long likeCount;//点赞计数
    @JsonProperty("isLiked")
    private boolean isLiked;//是否点赞
    @JsonProperty("isAuthor")
    private boolean isAuthor;//是否是评论作者
}

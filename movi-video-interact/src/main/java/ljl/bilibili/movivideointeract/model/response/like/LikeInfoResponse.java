package ljl.bilibili.movivideointeract.model.response.like;

import lombok.Data;

@Data
public class LikeInfoResponse {
    private Long likeCount;//点赞计数
    private boolean isLiked;//是否点赞
}

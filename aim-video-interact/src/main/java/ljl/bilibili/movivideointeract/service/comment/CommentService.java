package ljl.bilibili.movivideointeract.service.comment;

import ljl.bilibili.movivideointeract.model.enums.RankType;
import ljl.bilibili.movivideointeract.model.response.comment.CommentPublishResponse;
import ljl.bilibili.movivideointeract.model.response.comment.CommentResponse;
import ljl.bilibili.util.PageResult;

public interface CommentService {
    CommentPublishResponse publishComment(Long userId, Long videoId, Long topId,Long parentId, String content);
    PageResult<CommentResponse> getCommentsBatch(Long userId, Long videoId, Long topId, RankType sortedType, Double lastScore,Long cursor, Integer pageSize);
    // PageResult<CommentCountResponse> getCommentsStats(Long userId, BizContentType bizType,List<Long> targetIds);
    void deleteComment(Long userId, Long commentId, Long videoId);
}

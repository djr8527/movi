package ljl.bilibili.movivideointeract.service.like;

import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.response.like.LikeInfoResponse;
import ljl.bilibili.movivideointeract.model.response.like.RecentLikeVideoResponse;

import java.util.List;
import java.util.Map;

public interface LikeService {
    boolean getLikeStatus(Long userId, Long bizId, BizContentType bizType);

    void unLike(Long userId, Long bizId, BizContentType bizType, String nonce);

    void like(Long userId, Long bizId, BizContentType bizType, String nonce);

    long getLikeInfo(Long userId, Long bizId, BizContentType bizType);

    Map<Long, LikeInfoResponse> getLikeInfoBatch(Long userId, BizContentType bizType, List<Long> bizIds);

    List<Long> getRecentLikeIds(Long userId, int page, int pageSize, Long lastTime);

    List<RecentLikeVideoResponse> getRecentLikeVideos(Long userId, int page, int pageSize, Long lastTime);
}

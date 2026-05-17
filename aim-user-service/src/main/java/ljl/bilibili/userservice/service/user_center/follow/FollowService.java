package ljl.bilibili.userservice.service.user_center.follow;

import ljl.bilibili.api.model.UserRelationDTO;
import ljl.bilibili.userservice.model.response.follow.FollowStatResponse;
import ljl.bilibili.userservice.model.response.follow.IdolOrFansListResponse;
import ljl.bilibili.util.PageResult;

import java.util.List;
import java.util.Map;

public interface FollowService {
    void follow(Long followerId, Long followingId);

    void unFollow(Long followerId, Long followingId);

    PageResult<IdolOrFansListResponse> getIdolList(Long userId, int page, int size);

    PageResult<IdolOrFansListResponse> getFansList(Long userId, int page, int size);

    FollowStatResponse getFollowStat(Long userId);

    List<UserRelationDTO> checkIsFollowBatch(Long currentUserId, List<Long> targetIds);

    UserRelationDTO checkIsFollowBatch(Long currentUserId, Long targetId);
}

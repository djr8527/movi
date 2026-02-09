package ljl.bilibili.movivideointeract.service.videopage;

import ljl.bilibili.movivideointeract.model.response.videopage.RecommendVideoResponse;
import ljl.bilibili.movivideointeract.model.response.videopage.VideoDetailResponse;
import ljl.bilibili.util.PageResult;

public interface VideoPageService {
    VideoDetailResponse getVideoDetail(Long userId, Long videoId);

    PageResult<RecommendVideoResponse> getRecommendVideos(Long videoId, Integer pageNum, Integer pageSize);
}

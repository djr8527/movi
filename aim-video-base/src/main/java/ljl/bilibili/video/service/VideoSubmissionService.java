package ljl.bilibili.video.service;

import ljl.bilibili.util.PageResult;
import ljl.bilibili.video.model.request.QueryVideoSubmissionsRequest;
import ljl.bilibili.video.model.response.VideoSubmissionVO;

public interface VideoSubmissionService {
    PageResult<VideoSubmissionVO> queryVideoSubmissions(Long userId, QueryVideoSubmissionsRequest request);
}

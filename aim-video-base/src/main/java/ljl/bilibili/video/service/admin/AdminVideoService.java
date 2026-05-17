package ljl.bilibili.video.service.admin;

import ljl.bilibili.video.model.request.admin.VideoAuditRequest;
import ljl.bilibili.video.model.request.admin.VideoTakedownRequest;
import ljl.bilibili.video.model.response.admin.AdminVideoVO;
import ljl.bilibili.util.PageResult;

public interface AdminVideoService {
    PageResult<AdminVideoVO> listVideos(Integer status, Integer category, String keyword, Integer page, Integer size);
    void auditVideo(VideoAuditRequest request);
    void takedownVideo(VideoTakedownRequest request);
}

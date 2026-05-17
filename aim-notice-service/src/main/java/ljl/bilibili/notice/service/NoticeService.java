package ljl.bilibili.notice.service;

import ljl.bilibili.notice.model.response.NoticeListResponse;
import ljl.bilibili.notice.model.response.NoticeUnReadCountResponse;
import ljl.bilibili.util.PageResult;

public interface NoticeService {
    NoticeUnReadCountResponse checkUnReadCount(Long userId);

    PageResult<NoticeListResponse> listByType(Long userId, Integer type, Integer page, Integer size);

    void readAll(Long userId, Integer type);

    void readOne(Long userId, Long noticeId);
}

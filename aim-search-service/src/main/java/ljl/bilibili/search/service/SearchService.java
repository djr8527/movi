package ljl.bilibili.search.service;

import ljl.bilibili.search.model.request.VideoSearchRequest;
import ljl.bilibili.search.model.request.UserSearchRequest;
import ljl.bilibili.search.model.response.VideoSearchVO;
import ljl.bilibili.search.model.response.UserSearchVO;
import ljl.bilibili.util.PageResult;

import java.util.List;

public interface SearchService {

    /**
     * 视频关键词搜索（支持排序 + 时间范围筛选）
     * @param authorId Controller 解码后的作者 ID，可为 null
     */
    PageResult<VideoSearchVO> searchVideo(VideoSearchRequest request, Long authorId);

    /**
     * 用户关键词搜索（支持排序 + 关注状态）
     * @param currentUserId Controller 从 UserContext 获取的当前用户 ID，可为 null
     */
    PageResult<UserSearchVO> searchUser(UserSearchRequest request, Long currentUserId);

    /**
     * 搜索联想（completion suggest）
     */
    List<String> getSuggestion(String prefix);

    /**
     * 记录搜索关键词（upsert 到 suggestion 索引）
     */
    void recordSearchHistory(String keyword);
}

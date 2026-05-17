package ljl.bilibili.search.service;

import ljl.bilibili.search.model.request.CursorPageRequest;
import ljl.bilibili.search.model.response.CursorPageResult;
import ljl.bilibili.search.model.response.VideoSearchVO;

import java.util.List;

public interface RecommendService {

    /**
     * 首页推荐（按 hotScore 降序，游标分页）
     */
    CursorPageResult<VideoSearchVO> homeRecommend(CursorPageRequest request);

    /**
     * 分区推荐（按 category 过滤 + hotScore 降序，游标分页）
     */
    CursorPageResult<VideoSearchVO> categoryRecommend(String category, CursorPageRequest request);

    /**
     * 相似视频推荐（More Like This）
     */
    List<VideoSearchVO> relatedRecommend(Long videoId, Integer size);
}

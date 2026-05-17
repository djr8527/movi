package ljl.bilibili.search.service.impl;

import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.search.doc.VideoDoc;
import ljl.bilibili.search.model.request.CursorPageRequest;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.search.model.enums.CategoryEnum;
import ljl.bilibili.search.model.response.CursorPageResult;
import ljl.bilibili.search.model.response.VideoSearchVO;
import ljl.bilibili.search.repository.VideoEsRepository;
import ljl.bilibili.search.repository.VideoStatsRedisRepository;
import ljl.bilibili.search.service.RecommendService;
import com.github.benmanes.caffeine.cache.Cache;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
public class RecommendServiceImpl implements RecommendService {

    @Resource
    private VideoEsRepository videoEsRepository;

    @Resource
    private VideoStatsRedisRepository videoStatsRedisRepository;

    @Resource
    private Cache<String, CursorPageResult<VideoSearchVO>> recommendCache;

    @Resource
    private MinioProperties minioProperties;

    private static class CursorState {
        private final Float lastScore;
        private final Long lastVideoId;

        private CursorState(Float lastScore, Long lastVideoId) {
            this.lastScore = lastScore;
            this.lastVideoId = lastVideoId;
        }
    }

    @Override
    public CursorPageResult<VideoSearchVO> homeRecommend(CursorPageRequest request) {
        int size = request.getSize() == null ? 20 : request.getSize();
        CursorState cursorState = parseCursorSafely(request.getCursor());
        Float lastScore = cursorState.lastScore;
        Long lastVideoId = cursorState.lastVideoId;

        // 首屏缓存（无 cursor 时命中）
        boolean isFirstPage = lastScore == null;
        String cacheKey = "home:" + size;
        if (isFirstPage) {
            CursorPageResult<VideoSearchVO> cached = recommendCache.getIfPresent(cacheKey);
            if (cached != null) return cached;
        }

        try {
            // 查询 ES（category 传 null 表示不过滤分区）
            List<VideoDoc> docs = videoEsRepository.searchByHotScore(null, lastScore, lastVideoId, size);
            if (docs.isEmpty()) {
                return CursorPageResult.empty();
            }

            CursorPageResult<VideoSearchVO> result = buildCursorResult(docs, size);
            if (isFirstPage) {
                recommendCache.put(cacheKey, result);
            }
            return result;
        } catch (Exception e) {
            log.error("首页推荐失败", e);
            return CursorPageResult.empty();
        }
    }

    @Override
    public CursorPageResult<VideoSearchVO> categoryRecommend(String category, CursorPageRequest request) {
        // 如果传入的是中文分区名，转换为数字编码
        String categoryCode = resolveCategoryCode(category);

        int size = request.getSize() == null ? 20 : request.getSize();
        CursorState cursorState = parseCursorSafely(request.getCursor());
        Float lastScore = cursorState.lastScore;
        Long lastVideoId = cursorState.lastVideoId;

        // 首屏缓存（无 cursor 时命中）
        boolean isFirstPage = lastScore == null;
        String cacheKey = "cat:" + categoryCode + ":" + size;
        if (isFirstPage) {
            CursorPageResult<VideoSearchVO> cached = recommendCache.getIfPresent(cacheKey);
            if (cached != null) return cached;
        }

        try {
            List<VideoDoc> docs = videoEsRepository.searchByHotScore(categoryCode, lastScore, lastVideoId, size);
            if (docs.isEmpty()) {
                return CursorPageResult.empty();
            }

            CursorPageResult<VideoSearchVO> result = buildCursorResult(docs, size);
            if (isFirstPage) {
                recommendCache.put(cacheKey, result);
            }
            return result;
        } catch (Exception e) {
            log.error("分区推荐失败: category={}", category, e);
            return CursorPageResult.empty();
        }
    }

    @Override
    public List<VideoSearchVO> relatedRecommend(Long videoId, Integer size) {
        int actualSize = (size == null || size <= 0) ? 10 : size;

        try {
            List<VideoDoc> docs = videoEsRepository.moreLikeThis(videoId, actualSize);
            if (docs.isEmpty()) {
                return Collections.emptyList();
            }

            // 批量补全 Redis 统计数据
            List<Long> videoIds = docs.stream().map(VideoDoc::getVideoId).collect(Collectors.toList());
            Map<Long, Map<String, Integer>> statsMap = videoStatsRedisRepository.batchGetStats(videoIds);

            return docs.stream()
                    .map(doc -> toVideoSearchVO(doc, statsMap.get(doc.getVideoId())))
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.error("相似推荐失败: videoId={}", videoId, e);
            return Collections.emptyList();
        }
    }

    // ==================== 工具方法 ====================

    private CursorPageResult<VideoSearchVO> buildCursorResult(List<VideoDoc> docs, int size) {
        // 批量补全 Redis 统计数据
        List<Long> videoIds = docs.stream().map(VideoDoc::getVideoId).collect(Collectors.toList());
        Map<Long, Map<String, Integer>> statsMap = videoStatsRedisRepository.batchGetStats(videoIds);

        // 转 VO
        List<VideoSearchVO> voList = docs.stream()
                .map(doc -> toVideoSearchVO(doc, statsMap.get(doc.getVideoId())))
                .collect(Collectors.toList());

        // 构建 nextCursor
        VideoDoc lastDoc = docs.get(docs.size() - 1);
        String nextCursor = lastDoc.getHotScore() + "_" + lastDoc.getVideoId();
        boolean hasMore = docs.size() == size;

        return CursorPageResult.of(voList, nextCursor, hasMore);
    }

    private VideoSearchVO toVideoSearchVO(VideoDoc doc, Map<String, Integer> stats) {
        VideoSearchVO vo = new VideoSearchVO();
        vo.setVideoId(doc.getVideoId());
        vo.setTitle(doc.getTitle());
        vo.setDescription(doc.getDescription());
        vo.setCategory(doc.getCategory());
        vo.setAuthorUid(IdUtil.encode(doc.getAuthorId()));
        vo.setAuthorName(doc.getAuthorName());
        vo.setCoverUrl(processUrl(doc.getCoverUrl(), minioProperties.getBucket().getCover()));
        vo.setDuration(doc.getDuration());
        vo.setPublishTime(doc.getPublishTime());
        vo.setHotScore(doc.getHotScore());
        if (stats != null) {
            vo.setPlayCount(stats.getOrDefault("playCount", 0));
            vo.setLikeCount(stats.getOrDefault("likeCount", 0));
            vo.setCollectCount(stats.getOrDefault("collectCount", 0));
            vo.setCommentCount(stats.getOrDefault("commentCount", 0));
            vo.setDanmakuCount(stats.getOrDefault("danmakuCount", 0));
        }
        return vo;
    }

    private String processUrl(String url, String bucket) {
        if (!StringUtils.hasText(url)) {
            return "";
        }
        if (url.startsWith("http")) {
            return url;
        }
        return minioProperties.getEndpoint() + "/" + bucket + "/" + url;
    }

    private CursorState parseCursorSafely(String cursor) {
        if (cursor == null || cursor.isEmpty()) {
            return new CursorState(null, null);
        }
        try {
            String[] parts = cursor.split("_");
            if (parts.length != 2) {
                throw new IllegalArgumentException("cursor format error");
            }
            return new CursorState(Float.parseFloat(parts[0]), Long.parseLong(parts[1]));
        } catch (Exception e) {
            log.warn("非法 cursor，按首页处理: cursor={}", cursor);
            return new CursorState(null, null);
        }
    }

    private String resolveCategoryCode(String category) {
        if (category == null || category.isEmpty()) return category;
        // 已经是数字编码，直接返回
        try {
            Integer.parseInt(category);
            return category;
        } catch (NumberFormatException ignored) {
        }
        // 中文名转编码
        for (CategoryEnum c : CategoryEnum.values()) {
            if (c.getDesc().equals(category)) {
                return String.valueOf(c.getCode());
            }
        }
        return category;
    }
}

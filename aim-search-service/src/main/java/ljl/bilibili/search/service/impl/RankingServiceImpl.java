package ljl.bilibili.search.service.impl;

import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.search.doc.VideoDoc;
import ljl.bilibili.search.model.dto.RankingEntry;
import ljl.bilibili.search.model.enums.RankingPeriod;
import ljl.bilibili.search.model.response.RankingVO;
import ljl.bilibili.search.repository.RankingRedisRepository;
import ljl.bilibili.search.repository.VideoEsRepository;
import ljl.bilibili.search.repository.VideoStatsRedisRepository;
import ljl.bilibili.search.service.RankingService;
import ljl.bilibili.util.IdUtil;
import com.github.benmanes.caffeine.cache.Cache;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Slf4j
public class RankingServiceImpl implements RankingService {

    @Resource
    private RankingRedisRepository rankingRedisRepository;

    @Resource
    private VideoEsRepository videoEsRepository;

    @Resource
    private VideoStatsRedisRepository videoStatsRedisRepository;

    @Resource
    private Cache<String, List<RankingVO>> rankingCache;

    @Resource
    private MinioProperties minioProperties;

    @Override
    public List<RankingVO> getRanking(RankingPeriod period, Integer size) {
        int actualSize = (size == null || size <= 0) ? 100 : size;
        String cacheKey = period.name() + ":" + actualSize;

        List<RankingVO> cached = rankingCache.getIfPresent(cacheKey);
        if (cached != null) {
            return cached;
        }

        try {
            // 1. 从 Redis ZSet 获取 Top N（videoId + score）
            List<RankingEntry> entries = rankingRedisRepository.getTopN(period, actualSize);
            if (entries.isEmpty()) {
                return Collections.emptyList();
            }

            // 2. 提取 videoId 列表，批量查 ES 获取视频详情
            List<Long> videoIds = entries.stream()
                    .map(RankingEntry::getVideoId)
                    .collect(Collectors.toList());
            List<VideoDoc> docs = videoEsRepository.batchGet(videoIds);

            // 转为 Map 方便查找
            Map<Long, VideoDoc> docMap = docs.stream()
                    .collect(Collectors.toMap(VideoDoc::getVideoId, Function.identity()));

            // 3. 批量补全 Redis 统计数据
            Map<Long, Map<String, Integer>> statsMap = videoStatsRedisRepository.batchGetStats(videoIds);

            // 4. 组装 RankingVO，保持排行榜顺序，rank 从 1 开始
            List<RankingVO> result = new ArrayList<>();
            int rank = 1;
            for (RankingEntry entry : entries) {
                VideoDoc doc = docMap.get(entry.getVideoId());
                if (doc == null) {
                    continue;
                }
                Map<String, Integer> stats = statsMap.get(entry.getVideoId());
                RankingVO vo = new RankingVO();
                vo.setRank(rank++);
                vo.setVideoId(doc.getVideoId());
                vo.setTitle(doc.getTitle());
                vo.setCoverUrl(processUrl(doc.getCoverUrl(), minioProperties.getBucket().getCover()));
                vo.setAuthorUid(doc.getAuthorId() != null ? IdUtil.encode(doc.getAuthorId()) : null);
                vo.setAuthorName(doc.getAuthorName());
                vo.setDuration(doc.getDuration());
                vo.setPublishTime(doc.getPublishTime());
                vo.setScore(entry.getScore());
                if (stats != null) {
                    vo.setPlayCount(stats.getOrDefault("playCount", 0));
                    vo.setLikeCount(stats.getOrDefault("likeCount", 0));
                    vo.setCollectCount(stats.getOrDefault("collectCount", 0));
                    vo.setCommentCount(stats.getOrDefault("commentCount", 0));
                    vo.setDanmakuCount(stats.getOrDefault("danmakuCount", 0));
                }
                result.add(vo);
            }

            rankingCache.put(cacheKey, result);
            return result;
        } catch (Exception e) {
            log.error("获取排行榜失败: period={}", period, e);
            return Collections.emptyList();
        }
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
}

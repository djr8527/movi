package ljl.bilibili.search.consumer;

import cn.hutool.core.lang.TypeReference;
import cn.hutool.json.JSONUtil;
import ljl.bilibili.enums.CanalAction;
import ljl.bilibili.model.dto.CanalBean;
import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.search.constant.SearchMqConstant;
import ljl.bilibili.search.doc.VideoDoc;
import ljl.bilibili.search.repository.RankingRedisRepository;
import ljl.bilibili.search.repository.VideoEsRepository;
import ljl.bilibili.search.repository.VideoStatsRedisRepository;
import ljl.bilibili.search.service.HotScoreService;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.elasticsearch.ElasticsearchStatusException;
import org.elasticsearch.rest.RestStatus;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RocketMQMessageListener(
        topic = SearchMqConstant.ROCKETMQ_TOPIC_VIDEO_INFO_CHANGE,
        consumerGroup = SearchMqConstant.ROCKETMQ_CONSUMER_GROUP_CANAL_VIDEO_INFO
)
public class VideoChangeConsumer extends MqConsumerTemplate<String> {

    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Resource
    private VideoEsRepository videoEsRepository;
    @Resource
    private VideoStatsRedisRepository videoStatsRedisRepository;
    @Resource
    private RankingRedisRepository rankingRedisRepository;
    @Resource
    private HotScoreService hotScoreService;

    @Override
    protected void execute(String rawJson) {
        CanalBean<Map<String, String>> message = JSONUtil.toBean(rawJson,
                new TypeReference<CanalBean<Map<String, String>>>() {}, true);

        String table = message.getTable();
        String type = message.getType();

        if (!CanalAction.INSERT.name().equals(type)
                && !CanalAction.UPDATE.name().equals(type)
                && !CanalAction.DELETE.name().equals(type)) {
            return;
        }

        List<Map<String, String>> dataList = message.getData();
        if (dataList == null || dataList.isEmpty()) {
            return;
        }

        for (Map<String, String> data : dataList) {
            try {
                switch (table) {
                    case "t_video_info":
                        handleVideoInfo(type, data);
                        break;
                    case "t_stats_video":
                        handleVideoStats(type, data);
                        break;
                    default:
                        log.debug("VideoChangeConsumer 忽略表: {}", table);
                }
            } catch (IOException e) {
                // ES 网络/IO 异常 → 基础设施故障，抛出触发 MQ 重试（ES upsert 幂等，重试安全）
                throw new RuntimeException("ES 通信异常，触发 MQ 重试, table=" + table, e);
            } catch (ElasticsearchStatusException e) {
                if (isRetryable(e)) {
                    // ES 5xx / 429 → 集群暂不可用，抛出触发重试
                    throw new RuntimeException("ES 集群异常，触发 MQ 重试, table=" + table, e);
                }
                // ES 4xx (400 Bad Request 等) → 数据层面问题，重试无用，跳过
                log.error("ES 业务异常(不可重试)，跳过此记录, table={}, data={}", table, data, e);
            } catch (IllegalArgumentException e) {
                // 数据格式异常 → 脏数据，重试无用，跳过
                log.error("数据解析异常，跳过此记录, table={}, data={}", table, data, e);
            }
        }
    }

    // ==================== t_video_info ====================

    private void handleVideoInfo(String type, Map<String, String> data) throws IOException {
        Long videoId = Long.parseLong(data.get("id"));

        if (CanalAction.INSERT.name().equals(type)) {
            VideoDoc doc = new VideoDoc();
            doc.setVideoId(videoId);
            doc.setTitle(data.get("title"));
            doc.setDescription(data.get("intro"));
            doc.setCategory(data.get("category"));
            doc.setAuthorId(parseLong(data.get("user_id")));
            doc.setCoverUrl(data.get("cover_url"));
            doc.setVideoUrl(data.get("video_url"));
            doc.setDuration(parseInt(data.get("duration")));
            doc.setStatus(data.get("status"));
            doc.setPublishTime(parseDateTime(data.get("create_time")));
            doc.setAuthorName("");

            float hotScore = hotScoreService.calculate(0, 0, 0, 0, 0,
                    doc.getPublishTime() != null ? doc.getPublishTime() : LocalDateTime.now());
            doc.setHotScore(hotScore);

            // 核心操作：ES 写入，失败直接抛 IOException
            videoEsRepository.upsert(doc);
            log.info("视频新增同步 ES: videoId={}", videoId);

            // 辅助操作：Redis 初始化，失败降级
            initRedisStats(videoId);

        } else if (CanalAction.UPDATE.name().equals(type)) {
            VideoDoc doc = new VideoDoc();
            doc.setVideoId(videoId);
            if (data.containsKey("title")) doc.setTitle(data.get("title"));
            if (data.containsKey("intro")) doc.setDescription(data.get("intro"));
            if (data.containsKey("category")) doc.setCategory(data.get("category"));
            if (data.containsKey("status")) doc.setStatus(data.get("status"));
            if (data.containsKey("cover_url")) doc.setCoverUrl(data.get("cover_url"));

            videoEsRepository.partialUpdate(doc);
            log.info("视频更新同步 ES: videoId={}", videoId);

        } else if (CanalAction.DELETE.name().equals(type)) {
            videoEsRepository.delete(videoId);
            log.info("视频删除同步 ES: videoId={}", videoId);

            // 辅助操作：清理 Redis + 排行榜，失败降级
            cleanupRedis(videoId);
        }
    }

    // ==================== t_stats_video ====================

    private void handleVideoStats(String type, Map<String, String> data) throws IOException {
        if (!CanalAction.UPDATE.name().equals(type)) {
            return;
        }

        Long videoId = Long.parseLong(data.get("video_id"));

        int playCount = parseInt(data.get("play_count"));
        int likeCount = parseInt(data.get("like_count"));
        int collectCount = parseInt(data.get("collect_count"));
        int danmakuCount = parseInt(data.get("danmaku_count"));
        int commentCount = parseInt(data.get("comment_count"));

        // 辅助操作：Redis 读取 lastStats + 计算排行榜增量，失败降级
        updateRankingDegraded(videoId, playCount, likeCount, collectCount, danmakuCount, commentCount);

        // 辅助操作：Redis 更新当前 stats，失败降级
        updateRedisStatsDegraded(videoId, playCount, likeCount, collectCount, danmakuCount, commentCount);

        // 核心操作：ES 更新 hotScore，失败抛 IOException
        float hotScore = hotScoreService.calculate(playCount, likeCount, collectCount,
                commentCount, danmakuCount, LocalDateTime.now());
        videoEsRepository.updateHotScore(videoId, hotScore);

        log.info("视频数据变更同步: videoId={}", videoId);
    }

    // ==================== Redis 降级方法 ====================

    private void initRedisStats(Long videoId) {
        try {
            Map<String, Integer> zeroStats = buildZeroStats();
            videoStatsRedisRepository.setStats(videoId, zeroStats);
            videoStatsRedisRepository.setLastStats(videoId, zeroStats);
        } catch (Exception e) {
            log.warn("Redis 初始化 stats 降级, videoId={}，等待全量同步修复", videoId, e);
        }
    }

    private void cleanupRedis(Long videoId) {
        try {
            videoStatsRedisRepository.deleteStats(videoId);
        } catch (Exception e) {
            log.warn("Redis 清理 stats 降级, videoId={}", videoId, e);
        }
        try {
            rankingRedisRepository.removeVideo(videoId);
        } catch (Exception e) {
            log.warn("Redis 清理排行榜降级, videoId={}", videoId, e);
        }
    }

    private void updateRankingDegraded(Long videoId, int playCount, int likeCount,
                                       int collectCount, int danmakuCount, int commentCount) {
        try {
            Map<String, Integer> lastStats = videoStatsRedisRepository.getLastStats(videoId);
            int lastPlay = lastStats != null ? lastStats.getOrDefault("playCount", 0) : 0;
            int lastLike = lastStats != null ? lastStats.getOrDefault("likeCount", 0) : 0;
            int lastCollect = lastStats != null ? lastStats.getOrDefault("collectCount", 0) : 0;
            int lastDanmaku = lastStats != null ? lastStats.getOrDefault("danmakuCount", 0) : 0;
            int lastComment = lastStats != null ? lastStats.getOrDefault("commentCount", 0) : 0;

            double weightedDelta = (playCount - lastPlay) * 1.0
                    + (likeCount - lastLike) * 3.0
                    + (collectCount - lastCollect) * 4.0
                    + (commentCount - lastComment) * 2.0
                    + (danmakuCount - lastDanmaku) * 1.0;

            if (weightedDelta > 0) {
                rankingRedisRepository.incrementScore(videoId, weightedDelta);
            }
        } catch (Exception e) {
            log.warn("Redis 排行榜增量更新降级, videoId={}，排行榜数据可能不准确", videoId, e);
        }
    }

    private void updateRedisStatsDegraded(Long videoId, int playCount, int likeCount,
                                          int collectCount, int danmakuCount, int commentCount) {
        try {
            Map<String, Integer> currentStats = buildStats(playCount, likeCount, collectCount, danmakuCount, commentCount);
            videoStatsRedisRepository.setStats(videoId, currentStats);
            videoStatsRedisRepository.setLastStats(videoId, currentStats);
        } catch (Exception e) {
            log.warn("Redis 更新 stats 降级, videoId={}，等待全量同步修复", videoId, e);
        }
    }

    // ==================== 判断 ES 异常是否可重试 ====================

    private boolean isRetryable(ElasticsearchStatusException e) {
        RestStatus status = e.status();
        // 5xx 服务端错误 + 429 限流 → 可重试
        return status.getStatus() >= 500 || status == RestStatus.TOO_MANY_REQUESTS;
    }

    // ==================== 工具方法 ====================

    private Long parseLong(String value) {
        if (value == null || value.isEmpty()) return null;
        return Long.parseLong(value);
    }

    private int parseInt(String value) {
        if (value == null || value.isEmpty()) return 0;
        return Integer.parseInt(value);
    }

    private LocalDateTime parseDateTime(String value) {
        if (value == null || value.isEmpty()) return null;
        return LocalDateTime.parse(value, DATE_TIME_FMT);
    }

    private Map<String, Integer> buildZeroStats() {
        Map<String, Integer> map = new HashMap<>(8);
        map.put("playCount", 0);
        map.put("likeCount", 0);
        map.put("collectCount", 0);
        map.put("danmakuCount", 0);
        map.put("commentCount", 0);
        return map;
    }

    private Map<String, Integer> buildStats(int playCount, int likeCount, int collectCount,
                                            int danmakuCount, int commentCount) {
        Map<String, Integer> map = new HashMap<>(8);
        map.put("playCount", playCount);
        map.put("likeCount", likeCount);
        map.put("collectCount", collectCount);
        map.put("danmakuCount", danmakuCount);
        map.put("commentCount", commentCount);
        return map;
    }
}

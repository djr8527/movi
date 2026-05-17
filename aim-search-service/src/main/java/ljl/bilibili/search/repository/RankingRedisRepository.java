package ljl.bilibili.search.repository;

import ljl.bilibili.search.model.dto.RankingEntry;
import ljl.bilibili.search.model.enums.RankingPeriod;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Repository;

import javax.annotation.Resource;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

@Repository
public class RankingRedisRepository {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 增量累加到所有时间窗口排行榜
     */
    public void incrementScore(Long videoId, double weightedDelta) {
        String member = String.valueOf(videoId);
        // Pipeline 模式批量执行
        stringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            byte[] memberBytes = member.getBytes();
            for (RankingPeriod period : RankingPeriod.values()) {
                String key = buildKey(period);
                connection.zIncrBy(key.getBytes(), weightedDelta, memberBytes);
            }
            return null;
        });
    }

    /**
     * 从所有排行榜移除视频
     */
    public void removeVideo(Long videoId) {
        String member = String.valueOf(videoId);
        stringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            byte[] memberBytes = member.getBytes();
            for (RankingPeriod period : RankingPeriod.values()) {
                String key = buildKey(period);
                connection.zRem(key.getBytes(), memberBytes);
            }
            return null;
        });
    }

    /**
     * 获取指定时间窗口的 TopN
     */
    public List<RankingEntry> getTopN(RankingPeriod period, int size) {
        String key = buildKey(period);
        Set<ZSetOperations.TypedTuple<String>> tuples =
                stringRedisTemplate.opsForZSet().reverseRangeWithScores(key, 0, size - 1);
        if (tuples == null || tuples.isEmpty()) {
            return Collections.emptyList();
        }
        List<RankingEntry> result = new ArrayList<>(tuples.size());
        for (ZSetOperations.TypedTuple<String> tuple : tuples) {
            result.add(new RankingEntry(Long.parseLong(tuple.getValue()), tuple.getScore()));
        }
        return result;
    }

    /**
     * 构建完整 Redis key：keyPrefix + 日期格式化后缀
     * 例如 daily → "ranking:daily:2026-02-27"
     *      alltime → "ranking:alltime"（datePattern 为空则不拼日期）
     */
    private String buildKey(RankingPeriod period) {
        String prefix = period.getKeyPrefix();
        String datePattern = period.getDataPattern();
        if (datePattern == null || datePattern.isEmpty()) {
            return prefix;
        }
        String dateSuffix = LocalDate.now().format(DateTimeFormatter.ofPattern(datePattern));
        return prefix + dateSuffix;
    }
}

package ljl.bilibili.search.repository;

import ljl.bilibili.search.constant.RedisKeyConstant;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import javax.annotation.Resource;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Repository
@Slf4j
public class VideoStatsRedisRepository {
    @Resource
    private StringRedisTemplate stringRedisTemplate;

    private HashOperations<String, String, String> hashOps() {
        return stringRedisTemplate.opsForHash();
    }

    private String statsKey(Long videoId) {
        return RedisKeyConstant.VIDEO_STATS_PREFIX + videoId;
    }

    private String lastStatsKey(Long videoId) {
        return RedisKeyConstant.VIDEO_LAST_STATS_PREFIX + videoId;
    }

    /** 获取统计数据 */
    public Map<String, Integer> getStats(Long videoId) {
        Map<String, String> raw = hashOps().entries(statsKey(videoId));
        Map<String, Integer> result = new HashMap<>();
        raw.forEach((k, v) -> result.put(k, Integer.parseInt(v)));
        return result;
    }

    /** 设置统计数据 */
    public void setStats(Long videoId, Map<String, Integer> stats) {
        Map<String, String> raw = new HashMap<>();
        stats.forEach((k, v) -> raw.put(k, String.valueOf(v)));
        hashOps().putAll(statsKey(videoId), raw);
    }

    /** 获取上次快照 */
    public Map<String, Integer> getLastStats(Long videoId) {
        Map<String, String> raw = hashOps().entries(lastStatsKey(videoId));
        Map<String, Integer> result = new HashMap<>();
        raw.forEach((k, v) -> result.put(k, Integer.parseInt(v)));
        return result;
    }

    /** 设置上次快照 */
    public void setLastStats(Long videoId, Map<String, Integer> stats) {
        Map<String, String> raw = new HashMap<>();
        stats.forEach((k, v) -> raw.put(k, String.valueOf(v)));
        hashOps().putAll(lastStatsKey(videoId), raw);
    }

    /** 删除统计数据 */
    public void deleteStats(Long videoId) {
        stringRedisTemplate.delete(statsKey(videoId));
        stringRedisTemplate.delete(lastStatsKey(videoId));
    }

    /** 批量获取统计数据（Pipeline 优化） */
    public Map<Long, Map<String, Integer>> batchGetStats(List<Long> videoIds) {
        Map<Long, Map<String, Integer>> result = new HashMap<>();
        if (videoIds == null || videoIds.isEmpty()) return result;

        List<Object> pipelineResults = stringRedisTemplate.executePipelined(new RedisCallback<Object>() {
            @Override
            public Object doInRedis(RedisConnection connection) throws DataAccessException {
                for (Long videoId : videoIds) {
                    byte[] key = stringRedisTemplate.getStringSerializer().serialize(statsKey(videoId));
                    connection.hGetAll(key);
                }
                return null;
            }
        });

        for (int i = 0; i < videoIds.size(); i++) {
            Object raw = pipelineResults.get(i);
            if (raw instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, String> rawMap = (Map<String, String>) raw;
                if (!rawMap.isEmpty()) {
                    Map<String, Integer> stats = new HashMap<>();
                    rawMap.forEach((k, v) -> {
                        try {
                            stats.put(k, Integer.parseInt(v));
                        } catch (NumberFormatException e) {
                            stats.put(k, 0);
                        }
                    });
                    result.put(videoIds.get(i), stats);
                }
            }
        }
        return result;
    }
}

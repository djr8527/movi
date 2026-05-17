package ljl.bilibili.movivideointeract.consumer;


import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.movivideointeract.constant.InteractConstant;
import ljl.bilibili.movivideointeract.entity.stats.CommentStats;
import ljl.bilibili.movivideointeract.mapper.stats.CommentStatsMapper;
import ljl.bilibili.movivideointeract.model.dto.HotCacheInfo;
import ljl.bilibili.movivideointeract.model.message.CommentMessage;
import ljl.bilibili.movivideointeract.util.CommentScoreUtil;
import ljl.bilibili.movivideointeract.util.RedisKeyUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.*;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Slf4j
@Component
@RocketMQMessageListener(
        topic = InteractConstant.ROCKETMQ_TOPIC_COMMENT_HOT_REBUILD,
        consumerGroup = InteractConstant.ROCKETMQ_CONSUMER_GROUP_COMMENT_HOT)
public class CommentHotRebuildConsumer extends MqConsumerTemplate<CommentMessage> {

    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private CommentStatsMapper commentStatsMapper;

    // 建议在 Config 中配置好这个线程池，核心线程数建议设为 CPU 核数 * 2 (IO 密集型)
    @Resource(name = "hotRebuildPoolExecutor")
    private ThreadPoolTaskExecutor hotRebuildPoolExecutor;

    @Override
    protected void execute(CommentMessage message) {
        Long topId = message.getTopId();
        Long videoId = message.getVideoId();


        String keyHotComment;
        CompletableFuture<List<CommentStats>> futureLike;
        CompletableFuture<List<CommentStats>> futureReply;
        CompletableFuture<List<CommentStats>> futureTime;

        // 1. 任务编排
        if (topId == null && videoId != null) {
            // 根评论热榜
            keyHotComment = RedisKeyUtils.getKeyTopHotComment(videoId);
            futureLike = CompletableFuture.supplyAsync(() -> commentStatsMapper.getTopHotByLikeCount(videoId), hotRebuildPoolExecutor);
            futureReply = CompletableFuture.supplyAsync(() -> commentStatsMapper.getTopHotByReplyCount(videoId), hotRebuildPoolExecutor);
            futureTime = CompletableFuture.supplyAsync(() -> commentStatsMapper.getTopHotByTime(videoId), hotRebuildPoolExecutor);
        } else if (videoId == null && topId != null) {
            // 子评论热榜
            keyHotComment = RedisKeyUtils.getKeySubHotComment(topId);
            futureLike = CompletableFuture.supplyAsync(() -> commentStatsMapper.getSubHotByLikeCount(topId), hotRebuildPoolExecutor);
            futureReply = CompletableFuture.supplyAsync(() -> commentStatsMapper.getSubHotByReplyCount(topId), hotRebuildPoolExecutor);
            futureTime = CompletableFuture.supplyAsync(() -> commentStatsMapper.getSubHotByTime(topId), hotRebuildPoolExecutor);
        } else {
            log.warn("热榜重建参数异常: videoId:{}, topId:{}", videoId, topId);
            return;
        }

        // 2. 等待结果
        try {
            CompletableFuture.allOf(futureLike, futureReply, futureTime).join();
        } catch (Exception e) {
            log.error("热榜数据并行查询失败", e);
            return; // 快速失败，等待下一次 MQ 重试
        }

        // 3. 内存合并与去重
        Map<Long, CommentStats> candidateMap = new HashMap<>(2048);
        try {
            // 此时 get() 不会阻塞，因为前面 join 过了
            addToMap(candidateMap, futureLike.get());
            addToMap(candidateMap, futureReply.get());
            addToMap(candidateMap, futureTime.get());
        } catch (Exception e) {
            // 理论上不会进这里，除非 get 抛出异常
            log.error("结果集提取异常", e);
            return;
        }

        if (candidateMap.isEmpty()) {
            // 如果没有任何数据，直接删除缓存防止展示旧数据，或者直接返回
            stringRedisTemplate.delete(keyHotComment);
            return;
        }

        // 4. 算分与排序
        List<HotCacheInfo> hotCacheInfos = candidateMap.values().stream()
                .map(stats -> {
                    Double score = CommentScoreUtil.calculateGravityScore(
                            stats.getLikeCount(),
                            stats.getCommentCount(),
                            stats.getCreateTime(),
                            1.8); // 重力因子建议配置化

                    HotCacheInfo info = new HotCacheInfo();
                    info.setCommentId(stats.getId());
                    info.setHotScore(score);
                    return info;
                })
                .sorted(Comparator.comparing(HotCacheInfo::getHotScore).reversed())
                .limit(200)
                .collect(Collectors.toList());

        if (hotCacheInfos.isEmpty()) return;

        // 5. Redis 写入 (使用 Pipeline 优化 + 解决“只增不减”问题)
        // 必须转为 Set 才能给 add 使用
        Set<ZSetOperations.TypedTuple<String>> finalTuples = hotCacheInfos.stream()
                .map(info -> new DefaultTypedTuple<>(
                        String.valueOf(info.getCommentId()),
                        info.getHotScore()))
                .collect(Collectors.toSet());

        // 使用 Pipeline 执行：DEL + ZADD + EXPIRE，减少网络交互，保证原子性效果
        final String key = keyHotComment;
        // 根据videoId/topId判断是根评论还是子评论，确定Shadow Key
        final String shadowKey;
        if (topId == null && videoId != null) {
            // 根评论热榜
            shadowKey = RedisKeyUtils.getKeyTopShadowHotComment(videoId);
        } else if (videoId == null && topId != null) {
            // 子评论热榜
            shadowKey = RedisKeyUtils.getKeySubShadowHotComment(topId);
        } else {
            log.warn("热榜重建Shadow Key设置异常: videoId:{}, topId:{}", videoId, topId);
            shadowKey = null;
        }
        
        stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
            @Override
            public Object execute(RedisOperations operations) throws DataAccessException {
                // Step A: 先删除旧 Key (关键！解决旧数据残留问题)
                operations.delete(key);

                // Step B: 写入新 Top 200
                operations.opsForZSet().add(key, finalTuples);

                // Step C: 设置Shadow Key逻辑过期时间戳
                if (shadowKey != null) {
                    operations.opsForValue().set(shadowKey, String.valueOf(RedisKeyUtils.getTtlCommentLogical()));
                }

                // Step D: 设置过期时间 (兜底)
                operations.expire(key, RedisKeyUtils.getTtlCommentPhysics(), TimeUnit.SECONDS);
                if (shadowKey != null) {
                    operations.expire(shadowKey, RedisKeyUtils.getTtlCommentPhysics(), TimeUnit.SECONDS);
                }

                return null;
            }
        });

        log.info("热榜重建完成 | Key: {} | Count: {}", keyHotComment, finalTuples.size());
    }

    private void addToMap(Map<Long, CommentStats> map, List<CommentStats> list) {
        if (list == null || list.isEmpty()) return;
        for (CommentStats c : list) {
            // putIfAbsent 避免重复覆盖，虽然有了冗余 create_time 后覆盖也没事，但这样更稳妥
            map.putIfAbsent(c.getId(), c);
        }
    }
}

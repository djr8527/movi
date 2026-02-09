package ljl.bilibili.movivideointeract.service.like.impl;

import cn.hutool.core.util.RandomUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
// import ljl.bilibili.client.notice.SendNoticeClient;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.movicommonmq.service.MqSender;
import ljl.bilibili.movivideointeract.entity.like.Like;
import ljl.bilibili.movivideointeract.mapper.like.LikeMapper;
import ljl.bilibili.movivideointeract.mapper.stats.CommentStatsMapper;
import ljl.bilibili.movivideointeract.mapper.stats.VideoStatsMapper;
import ljl.bilibili.movivideointeract.model.message.LikeMessage;
import ljl.bilibili.movivideointeract.model.RedisData;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.BizExceptionCode;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import ljl.bilibili.movivideointeract.model.enums.LikeOpType;
import ljl.bilibili.movivideointeract.model.response.like.LikeInfoResponse;
import ljl.bilibili.movivideointeract.service.like.LikeService;
import ljl.bilibili.movivideointeract.util.ContentAuthorCache;
import ljl.bilibili.movivideointeract.util.RedisKeyUtils;
import ljl.bilibili.movivideointeract.util.StatLocalBuffer;
import ljl.bilibili.util.DateTimeUtils;
import ljl.bilibili.util.LuaUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static ljl.bilibili.movivideointeract.constant.InteractConstant.*;

/**
 * 点赞
 */
@Service
@Slf4j
public class LikeServiceImpl implements LikeService {

    @Resource
    private LikeMapper likeMapper;
    // @Resource
    // private SendNoticeClient client;
    @Resource
    private MqSender mqSender;
    @Resource
    private ContentAuthorCache contentAuthorCache;
    @Resource
    private LuaUtil luaUtil;

    @Resource(name = "rebuildCacheThreadPoolExecutor")
    ThreadPoolTaskExecutor rebuildCacheExecutor;

    @Resource
    private StatLocalBuffer statLocalBuffer;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource(name = "checkLikeStatusScript")
    private DefaultRedisScript<Long> checkLikeStatusScript;
    @Resource(name = "unlockScript")
    private DefaultRedisScript<Long> unlockScript;
    @Resource(name = "addIfExistScript")
    private DefaultRedisScript<Long> addIfExistScript;

    // @Qualifier("jacksonObjectMapper")
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private VideoStatsMapper videoStatsMapper;
    @Autowired
    private CommentStatsMapper commentDataMapper;

    @Override
    public void like(Long userId, Long bizId, BizContentType bizType, String nonce) {
        //part1 点赞记录流
        //当前用户

        // 1.查询点赞状态 key-> interaction:like:{userId} ,filed:{bizType}:{contentId},value:{1})(取消点赞、无变化、点赞)
        String likeStatusKey = RedisKeyUtils.getKeyStatus(InteractOperationType.OPERATION_LIKE, userId);
        String likeStatusFiled = RedisKeyUtils.getFieldStatus(bizType, bizId);
        Long status = luaUtil.executeScript(
                checkLikeStatusScript,
                Collections.singletonList(likeStatusKey),
                likeStatusFiled,
                LikeOpType.OP_LIKE.getCode(),
                1,
                RedisKeyUtils.getExpireTimeStatus()
        );

        if (status == -1) {
            // 已经点赞过了
            return;
        }
        // 查询内容作者
        Long authorId = contentAuthorCache.getAuthorId(bizType, bizId);//被点赞用户
        if (authorId == null) {
            stringRedisTemplate.opsForHash().delete(likeStatusKey, likeStatusFiled);
            throw new BusinessException(BizExceptionCode.CANNOT_FIND_AUTHOR, "视频信息异常");
        }

        // 点赞成功
        // 2.发送mq异步插入点赞记录
        LikeMessage message = LikeMessage.builder()
                .userId(userId)
                .targetId(bizId)
                .targetType(bizType)
                .authorId(authorId)
                .createTime(LocalDateTime.now())
                .build();
        try {
            // 顺序消费，确保点赞在取消点赞之前消费
            String key = userId + ":" + bizId + ":" + ROCKETMQ_TAG_LIKE + ":" + nonce;
            String hashKey = userId.toString();
            mqSender.sendOrderly(
                    ROCKETMQ_TOPIC_LIKE,
                    ROCKETMQ_TAG_LIKE,
                    key,
                    hashKey,
                    message);
        } catch (Exception e) {
            // 发送失败->快速失败 fast fail
            stringRedisTemplate.opsForHash().delete(likeStatusKey, likeStatusFiled);
            log.error("点赞MQ发送失败，已回滚: userId={}, videoId={}", userId, bizId, e);
            // 抛出异常,告诉前端操作失败，不要显示“已点赞”
            throw new BusinessException(BizExceptionCode.MQ_SEND_ERROR, "网络抖动，请重试");
        }

        // part2 点赞计数流
        // 1.本地缓存写入点赞计数
        statLocalBuffer.increment(bizType, InteractOperationType.OPERATION_LIKE, bizId, 1);
        // 2.本地缓存写入用户点赞计数
        if(BizContentType.BIZ_VIDEO.equals(bizType)){
            // 作者点赞计数
            statLocalBuffer.increment(BizContentType.BIZ_USER, InteractOperationType.OPERATION_LIKE, authorId, 1);
            // 用户最近点赞列表
            luaUtil.executeScript(
                    addIfExistScript,
                    Collections.singletonList(RedisKeyUtils.getKeyRecentLike(userId)),
                    System.currentTimeMillis(),
                    bizId,
                    RedisKeyUtils.getRecentLikeCacheLimit(),
                    RedisKeyUtils.getExpireTimeRecentLike());
        }
    }


    /**
     * 撤销点赞
     */
    @Override
    public void unLike(Long userId, Long bizId, BizContentType bizType, String nonce) {
        //part1 点赞记录流
        // 1.查询点赞状态 (点赞则插入记录，取消点赞、无变化、点赞)
        String likeStatusKey = RedisKeyUtils.getKeyStatus(InteractOperationType.OPERATION_LIKE, userId);
        String likeStatusFiled = RedisKeyUtils.getFieldStatus(bizType, bizId);

        Long status = luaUtil.executeScript(
                checkLikeStatusScript,
                Collections.singletonList(likeStatusKey),
                likeStatusFiled,
                LikeOpType.OP_UNLIKE.getCode(),
                0,
                RedisKeyUtils.getExpireTimeStatus()
        );

        if (status == -1) {
            // 已经点赞过了
            return;
        }
        // 查询内容作者
        Long authorId = contentAuthorCache.getAuthorId(bizType, bizId);//被点赞用户
        if (authorId == null) {
            stringRedisTemplate.opsForHash().put(likeStatusKey, likeStatusFiled, 1);
            throw new BusinessException(BizExceptionCode.CANNOT_FIND_AUTHOR, "视频信息异常");
        }

        // 点赞成功
        // 2.发送mq异步插入点赞记录
        LikeMessage message = LikeMessage.builder()
                .userId(userId)
                .targetId(bizId)
                .targetType(bizType)
                .authorId(authorId)
                .createTime(LocalDateTime.now())
                .build();
        try {
            // 顺序消费，确保点赞在取消点赞之前消费
            String key = userId + ":" + bizId + ":" + ROCKETMQ_TAG_UNLIKE + ":" + nonce;
            String hashKey = userId.toString();
            mqSender.sendOrderly(
                    ROCKETMQ_TOPIC_LIKE,
                    ROCKETMQ_TAG_UNLIKE,
                    key,
                    hashKey,
                    message);
        } catch (Exception e) {
            // 发送失败->快速失败 fast fail
            stringRedisTemplate.opsForHash().put(likeStatusKey, likeStatusFiled, 1);
            log.error("点赞MQ发送失败，已回滚: userId={}, videoId={}", userId, bizId, e);
            // 抛出异常,告诉前端操作失败，不要显示“已点赞”
            throw new BusinessException(BizExceptionCode.MQ_SEND_ERROR, "网络抖动，请重试");
        }

        // part2 点赞计数流
        // 1.本地缓存写入视频点赞计数
        statLocalBuffer.increment(bizType, InteractOperationType.OPERATION_LIKE, bizId, -1);
        // 2.本地缓存写入用户点赞计数
        if(BizContentType.BIZ_VIDEO.equals(bizType)){
            // 作者点赞计数
            statLocalBuffer.increment(BizContentType.BIZ_USER, InteractOperationType.OPERATION_LIKE, authorId, -1);
            // 删除用户最近点赞列表缓存
            stringRedisTemplate.delete(RedisKeyUtils.getKeyRecentLike(userId));
        }
    }

    @Override
    public boolean getLikeStatus(Long userId, Long bizId, BizContentType bizType) {
        String likeStatusKey = RedisKeyUtils.getKeyStatus(InteractOperationType.OPERATION_LIKE, userId);
        String likeStatusFiled = RedisKeyUtils.getFieldStatus(bizType, bizId);

        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(likeStatusKey))) {
            //key存在说明点赞了. 不存在，说明未点赞，或者取消点赞了
            return stringRedisTemplate.opsForHash().get(likeStatusKey, likeStatusFiled) != null;
        }
        //key不存在，查db重建缓存
        Map<String, String> cache = new HashMap<>(512);
        cache.put("_field", "1");//占位，防止field删除后，将key也删除
        return rebuildLikeStatusCache(likeStatusKey, bizType, Collections.singletonList(bizId), userId, cache).get(bizId);
    }

    @Override
    public long getLikeInfo(Long userId, Long bizId, BizContentType bizType) {
        //先查全量缓存，缓存未命中查db
        String viewKey = RedisKeyUtils.getKeyStatsView(bizType, bizId);
        String incKey = RedisKeyUtils.getKeyStatsInc(bizType, bizId);
        String field = RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_LIKE);

        String lock = "lock:" + viewKey + ":" + field;

        // 设置最大重试时间 (例如 2000ms)，防止死锁等待
        long deadline = System.currentTimeMillis() + 2000;
        while (System.currentTimeMillis() < deadline) {
            if (!stringRedisTemplate.hasKey(viewKey)) {// key不存在，说明是冷数据物理过期/首次查询，需要同步重建缓存+重试
                String currentThread = Thread.currentThread().getName();
                if (tryLock(lock, currentThread)) {
                    try {
                        // Double Check (双重检查)
                        // 防止线程B醒来后，线程A已经建好了，B重复查库
                        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(viewKey))) {
                            continue;
                        }

                        return rebuildLikeStatsCache(bizType, bizId, incKey, viewKey, field, true);
                    } finally {
                        unlock(lock, currentThread);
                    }
                } else {
                    try {
                        Thread.sleep(50);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            } else {//key存在，则查询全量缓存
                Object jsonObj = stringRedisTemplate.opsForHash().get(viewKey, field);
                if (jsonObj == null) { //key存在但是field不存在（比如有点赞但是没有评论或者有评论没点赞过）
                    asyncRebuild(bizId, bizType, lock, incKey, viewKey, field);
                    return 0L;
                } else {
                    String jsonStr = (String) jsonObj;
                    try {
                        // 反序列化恢复泛型参数
                        RedisData<Long> redisData = objectMapper.readValue(
                                jsonStr,
                                new TypeReference<RedisData<Long>>() {
                                });
                        long now = System.currentTimeMillis();
                        if (redisData.getExpireTime() < now) { //过期，数据纠正，setnx抢锁异步重建缓存
                            asyncRebuild(bizId, bizType, lock, incKey, viewKey, field);
                        }
                        //抢锁成功或者失败都返回旧数据，等待缓存异步重建
                        return redisData.getData();
                    } catch (JsonProcessingException e) {
                        log.error("反序列化缓存数据失败, key:{}, hashKey:{},bizId:{},bizType:{}", viewKey, field,bizId,bizType, e);
                        // 降级策略：如果解析失败，删除脏数据，并尝试同步重建（或者直接返回0等待下次重建）
                        stringRedisTemplate.opsForHash().delete(viewKey, field);
                        // 重试，触发重建
                        continue;
                    }
                }
            }
        }
        // 如果循环结束还没返回，说明超时了
        log.error("查询点赞超时 bizId:{},bizType:{}", bizId,bizType);
        // 降级策略：返回 -1 提示前端重试
        return -1L;
    }

    @Override
    public Map<Long, LikeInfoResponse> getLikeInfoBatch(Long userId, BizContentType bizType, List<Long> bizIds) {
        Map<Long, LikeInfoResponse> resultMap = new HashMap<>(bizIds.size());
        List<Long> missingStatusBizIds = new ArrayList<>(bizIds.size());
        List<Long> missingCountBizIds = new ArrayList<>(bizIds.size());
        List<Long> rebuildCountBizIds = new ArrayList<>(bizIds.size());

        // 1.查询redis中存在的key(pipeline批量查询,减少rtt时间)
        String userStatusKey = (userId != null) ?
                RedisKeyUtils.getKeyStatus(InteractOperationType.OPERATION_LIKE, userId) : null;
        List<Object> pipelinedResults = stringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            if (userId != null) {
                byte[] likeKeyBytes = userStatusKey.getBytes(StandardCharsets.UTF_8);
                // A.查询点赞状态key - idx 0
                connection.exists(likeKeyBytes);
                byte[][] likeFieldsBytes = bizIds.stream().map(id ->
                                RedisKeyUtils.getFieldStatus(bizType, id).getBytes(StandardCharsets.UTF_8))
                        .toArray(byte[][]::new);
                // B.查询点赞状态 - idx 1
                connection.hMGet(likeKeyBytes, likeFieldsBytes);
            }

            // C.查viewKey是否存在 - idx 2
            for (Long bizId : bizIds) {
                String viewKey = RedisKeyUtils.getKeyStatsView(bizType, bizId); //一个key多个field能用hmget，但是多个key不能用
                connection.exists(viewKey.getBytes(StandardCharsets.UTF_8));

                // D.查计数value -idx 3
                String field = RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_LIKE);
                connection.hGet(
                        viewKey.getBytes(StandardCharsets.UTF_8),
                        field.getBytes(StandardCharsets.UTF_8));
            }
            return null;
        });

        // 2.解析pipeline结果
        int pipelineOffset = 0;

        // 一次性解析点赞状态结果
        Boolean likeStatusKeyExists = false;
        List<Object> likeStatusValues = null;
        if (userStatusKey != null) {
            likeStatusKeyExists = (Boolean) pipelinedResults.get(0);
            likeStatusValues = (List<Object>) pipelinedResults.get(1);
            pipelineOffset = 2;
        }

        for (int i = 0; i < bizIds.size(); i++) {
            LikeInfoResponse response = new LikeInfoResponse();
            Long bizId = bizIds.get(i);
            // A。点赞状态结果解析
            if (userId != null) {
                if (likeStatusKeyExists) {
                    response.setLiked(likeStatusValues.get(i) != null);
                } else {//状态key不存在，加入到丢失id集合，等待查db并重建缓存
                    missingStatusBizIds.add(bizId);
                }
            } else {//游客默认未点赞
                response.setLiked(false);
            }

            // B.全量缓存计数key是否存在
            Boolean keyExists = (Boolean) pipelinedResults.get(pipelineOffset);
            // key不存在->加入missIds
            if (!keyExists) {
                missingCountBizIds.add(bizId);
            } else {// C.全量缓存计数值
                Object jsonObj = pipelinedResults.get(pipelineOffset + 1);
                // key存在field不存在，即点赞数0L，异步重建缓存
                if (jsonObj == null) {
                    response.setLikeCount(0L);
                    rebuildCountBizIds.add(bizId);
                } else {
                    // byte[] jsonBytes = (byte[]) jsonObj;
                    String jsonStr = (String) jsonObj;
                    try {
                        RedisData<Long> redisData = objectMapper.readValue(jsonStr, new TypeReference<RedisData<Long>>() {
                        });
                        // key存在，field存在，逻辑过期，返回旧数据，加入rebuildIds
                        long now = System.currentTimeMillis();
                        if (redisData.getExpireTime() < now) {
                            rebuildCountBizIds.add(bizId);
                        }
                        // key存在，在有效期内，返回缓存数据
                        response.setLikeCount(redisData.getData());
                    } catch (IOException e) {
                        // 解析失败，加入missIds重建缓存
                        missingCountBizIds.add(bizId);
                    }
                }
            }
            resultMap.put(bizId, response);
            pipelineOffset+=2;
        }

        // 3.遍历missingIds重建缓存,不存在的keys降级查询db，同时重建缓存
        // 2.1 缓存未命中的点赞状态缓存重建
        if (!missingStatusBizIds.isEmpty()) {
            String likeStatusKey = RedisKeyUtils.getKeyStatus(InteractOperationType.OPERATION_LIKE, userId);
            Map<String, String> cache = new HashMap<>(512);
            cache.put("_field", "1");//占位，防止field删除后，将key也删除
            Map<Long, Boolean> rebuildResultMap = rebuildLikeStatusCache(likeStatusKey, bizType, missingStatusBizIds, userId, cache);
            for (Long missingStatusBizId : missingStatusBizIds) {
                LikeInfoResponse response = resultMap.getOrDefault(missingStatusBizId, new LikeInfoResponse());
                response.setLiked(rebuildResultMap.get(missingStatusBizId));
                resultMap.put(missingStatusBizId, response);
            }
        }

        // 3.2 缓存未命中或者解析失败的点赞计数缓存同步重建（拿到db中点赞计数结果）
        if (!missingCountBizIds.isEmpty()) {
            for (Long missingCountBizId : missingCountBizIds) {
                LikeInfoResponse response = resultMap.getOrDefault(missingCountBizId, new LikeInfoResponse());

                String viewKey = RedisKeyUtils.getKeyStatsView(bizType, missingCountBizId);
                String incKey = RedisKeyUtils.getKeyStatsInc(bizType, missingCountBizId);
                String field = RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_LIKE);
                String lock = "lock:" + viewKey + ":" + field;
                String currentThread = Thread.currentThread().getName();

                if (tryLock(lock, currentThread)) {
                    try {
                        // Double Check (双重检查)
                        // 防止线程B醒来后，线程A已经建好了，B重复查库
                        Object jsonObj = stringRedisTemplate.opsForHash().get(viewKey, field);
                        if (jsonObj != null) {
                            String jsonStr = (String) jsonObj;
                            try {
                                RedisData<Long> redisData = objectMapper.readValue(
                                        jsonStr,
                                        new TypeReference<RedisData<Long>>() {
                                        });
                                // 过期返回旧数据，未过期直接返回缓存数据
                                response.setLikeCount(redisData.getData());
                                continue;
                            } catch (JsonProcessingException e) {
                                log.error("反序列化缓存数据失败, key:{}, hashKey:{}, bizId:{}", viewKey, field, missingCountBizId, e);
                                // 向下走重建流程
                            }
                        }
                        response.setLikeCount(rebuildLikeStatsCache(bizType, missingCountBizId, incKey, viewKey, field, true));
                    } finally {
                        unlock(lock, currentThread);
                    }
                } else {
                    // 降级策略：只读库
                    log.warn("批量查询点赞数抢锁失败，触发降级 bizType:{}, bizId:{}", bizType, missingCountBizId);
                    response.setLikeCount(rebuildLikeStatsCache(bizType, missingCountBizId, incKey, viewKey, field, false));
                }
                resultMap.put(missingCountBizId, response);
            }
        }

        // 2.3 缓存命中，但是逻辑过期的点赞计数缓存异步重建（不需要点赞计数结果）
        if (!rebuildCountBizIds.isEmpty()) {
            for (Long rebuildCountBizId : rebuildCountBizIds) {
                String viewKey = RedisKeyUtils.getKeyStatsView(bizType, rebuildCountBizId);
                String incKey = RedisKeyUtils.getKeyStatsInc(bizType, rebuildCountBizId);
                String field = RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_LIKE);
                String lock = "lock:" + viewKey + ":" + field;
                asyncRebuild(rebuildCountBizId, bizType, lock, incKey, viewKey, field);
            }
        }
        return resultMap;
    }

    /**
     * 获取最近点赞列表 ID
     */
    public List<Long> getRecentLikeIds(Long userId, int page, int pageSize,Long lastTime){
        int start = (page-1)*pageSize;
        int end = start+pageSize-1;
        int cacheLimit = RedisKeyUtils.getRecentLikeCacheLimit();
        if(end < cacheLimit){// <100条查询redis
            String redisKey = RedisKeyUtils.getKeyRecentLike(userId);
            Set<String> idSet = stringRedisTemplate.opsForZSet().reverseRange(redisKey, start, end);
            if(idSet!=null && !idSet.isEmpty()){
                stringRedisTemplate.expire(redisKey,RedisKeyUtils.getExpireTimeRecentLike(),TimeUnit.SECONDS);
                return idSet.stream().map(Long::valueOf).collect(Collectors.toList());
            }
            return rebuildCacheAndGet(redisKey,cacheLimit,userId,page,pageSize);
        }
        // >100条查询redis
        return queryFromDb(userId,page,pageSize,lastTime);
    }


    /**
     * 重建缓存并返回当前页数据
     */
    private List<Long> rebuildCacheAndGet(String redisKey,int cacheLimit,Long userId, int page, int pageSize) {
        // 1. 查 DB 最近 100 条 (作为缓存预热)
        List<Like> top100Likes = likeMapper.selectList(new LambdaQueryWrapper<Like>()
                .eq(Like::getUserId, userId)
                .orderByDesc(Like::getCreateTime)
                .last("LIMIT " + cacheLimit));

        if (top100Likes.isEmpty()) {
            return new ArrayList<>();
        }

        // 2. 写入 Redis (Pipeline)
        stringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            byte[] keyBytes = redisKey.getBytes();
            connection.del(keyBytes);//确保重建缓存绝对干净

            for (Like like : top100Likes) {
                long score = like.getCreateTime().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                connection.zAdd(keyBytes, score, like.getTargetId().toString().getBytes());
            }
            connection.expire(keyBytes, RedisKeyUtils.getExpireTimeRecentLike());
            return null;
        });

        // 3. 内存分页返回 (因为我们查了 100 条，但前端只要当前页的 10/20 条)
        // 比如 page=2, pageSize=10 -> 需要 index 10~19
        int fromIndex = (page - 1) * pageSize;
        if (fromIndex >= top100Likes.size()) {
            return new ArrayList<>(); // 只有 5 条，你查第 2 页，返回空
        }
        int toIndex = Math.min(fromIndex + pageSize, top100Likes.size());

        return top100Likes.subList(fromIndex, toIndex).stream()
                .map(Like::getTargetId)
                .collect(Collectors.toList());
    }

    /**
     * 纯 DB 查询 (用于深分页)
     */
    private List<Long> queryFromDb(Long userId, int page, int pageSize,Long lastTime) {
        // 正常的分页查询
        LambdaQueryWrapper<Like> wrapper = new LambdaQueryWrapper<Like>()
                .select(Like::getTargetId, Like::getCreateTime) // 只查需要的字段
                .eq(Like::getUserId, userId)
                .orderByDesc(Like::getCreateTime)
                .last("LIMIT " + pageSize); // 永远只取 pageSize 条

        // 如果不是第一页，加上游标条件
        if (lastTime != null) {
            // 这里的 lastTime 是上一页最后一条的毫秒时间戳，转成 LocalDateTime
            LocalDateTime cursorTime = DateTimeUtils.fromEpochMilli(lastTime);
            wrapper.lt(Like::getCreateTime, cursorTime);
        }

        return likeMapper.selectList(wrapper).stream()
                .map(Like::getTargetId)
                .collect(Collectors.toList());
    }

    // ======================私有辅助方法===========================

    /**
     * 异步重建点赞计数缓存
     */
    public void asyncRebuild(Long bizId, BizContentType bizType, String lock, String incKey, String viewKey, String field) {
        // 使用 UUID 或特定标识，确保异步线程能解开，这里简单起见用 "AsyncJob"
        String asyncLockVal = Thread.currentThread().getName()+"AsyncJob-" + UUID.randomUUID().toString();
        if (tryLock(lock, asyncLockVal)) {
            CompletableFuture.runAsync(() -> {
                try {
                    rebuildLikeStatsCache(bizType, bizId, incKey, viewKey, field, true);
                } catch (Exception e) {
                    log.error("异步重建点赞缓存失败, bizType:{}, bizId:{}", bizType, bizId, e);
                } finally {
                    unlock(lock, asyncLockVal);
                }
            }, rebuildCacheExecutor);
        }
    }

    /**
     * 重建点赞计数全量缓存（查询某一视频、某一评论的点赞数的全量缓存）
     */
    public long rebuildLikeStatsCache(BizContentType bizType, Long bizId, String incKey, String viewKey, String hashKey, boolean isRebuildCache) {
        switch (bizType) {
            case BIZ_VIDEO:
                return rebuildCustomLikeStatsCache(videoStatsMapper, "video_id", bizId, incKey, viewKey, hashKey, isRebuildCache);
            case BIZ_COMMENT:
                return rebuildCustomLikeStatsCache(commentDataMapper, "comment_id", bizId, incKey, viewKey, hashKey, isRebuildCache);
            default:
                return 0L;
        }
    }

    public  <T> long rebuildCustomLikeStatsCache(BaseMapper<T> mapper, String idColumn, Long bizId, String incKey, String viewKey, String hashKey, boolean isRebuildCache) {
        // 已刷盘数据
        QueryWrapper<T> wrapper = new QueryWrapper<>();
        wrapper.eq(idColumn, bizId).select("like_count");
        Map<String, Object> map = mapper.selectMaps(wrapper).stream().findFirst().orElse(null);
        long dbCnt = 0L;
        if (map != null && map.get("like_count") != null) {
            dbCnt = Long.parseLong(map.get("like_count").toString());
        }
        Object incObj = stringRedisTemplate.opsForHash().get(incKey, hashKey);
        // 未刷盘数据
        long incCnt = 0L;
        if (incObj != null) {
            incCnt = Long.parseLong((String) incObj);
        }
        // 构造带逻辑过期的全量缓存数据
        long viewCnt = dbCnt + incCnt;
        RedisData<Long> viewCache = new RedisData<>();
        viewCache.setData(viewCnt);
        viewCache.setExpireTime(System.currentTimeMillis() + RedisKeyUtils.getExpireTimeStatsViewLogic());

        // 重建缓存
        if (isRebuildCache) {
            try {
                String viewCacheJsonStr = objectMapper.writeValueAsString(viewCache);
                stringRedisTemplate.opsForHash().put(viewKey, hashKey, viewCacheJsonStr);
                stringRedisTemplate.expire(viewKey, RedisKeyUtils.getExpireTimeStatsViewPhysics(), TimeUnit.SECONDS);
            } catch (JsonProcessingException e) {
                log.warn("点赞缓存JSON序列化异常, bizId:{}", bizId, e);
            }
        }
        return viewCnt;
    }


    /**
     * 尝试获取互斥锁
     */
    private boolean tryLock(String key, String value) {
        int randomExpireTime = 30+ RandomUtil.randomInt(0,5);
        return Boolean.TRUE.equals(stringRedisTemplate.opsForValue().setIfAbsent(key, value, randomExpireTime, TimeUnit.SECONDS));
    }

    /**
     * 释放锁
     */
    private void unlock(String key, String value) {
        luaUtil.executeScript(unlockScript, Collections.singletonList(key), value);
    }

    /**
     * 重建userId点赞状态缓存
     * 最多支持5k条记录避免大key问题
     */
    public Map<Long, Boolean> rebuildLikeStatusCache(String key, BizContentType bizType, List<Long> bizIds, Long userId, Map<String, String> cache) {
        Map<Long, Boolean> resultMap = new HashMap<>(64);
        // 限制缓存重建最近5000条(指定业务类型)
        List<Like> likeList = likeMapper.selectList(new LambdaQueryWrapper<Like>()
                .eq(Like::getUserId, userId)
                .eq(Like::getTargetType,bizType)
                .orderByDesc(Like::getCreateTime)
                .last(" limit 0,5000"));

        for (Like like : likeList) {
            String field = RedisKeyUtils.getFieldStatus(like.getTargetType(), like.getTargetId());
            cache.put(field, "1");
        }

        stringRedisTemplate.opsForHash().putAll(key, cache);
        stringRedisTemplate.expire(key, RedisKeyUtils.getExpireTimeStatus(), TimeUnit.SECONDS);

        Set<Long> likeSet = likeList.stream().map(Like::getTargetId).collect(Collectors.toSet());

        for (Long bizId : bizIds) {
            if (likeSet.contains(bizId)) {
                resultMap.put(bizId,true);
            }else {
                resultMap.put(bizId,false);
            }
        }
        return resultMap;
    }
}

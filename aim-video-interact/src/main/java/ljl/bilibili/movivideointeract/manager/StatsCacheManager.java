package ljl.bilibili.movivideointeract.manager;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import ljl.bilibili.movivideointeract.mapper.stats.CommentStatsMapper;
import ljl.bilibili.movivideointeract.mapper.stats.VideoStatsMapper;
import ljl.bilibili.movivideointeract.model.dto.RedisData;
import ljl.bilibili.movivideointeract.model.dto.StatsInfo;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import ljl.bilibili.movivideointeract.util.RedisKeyUtils;
import ljl.bilibili.movivideointeract.util.RedisLockUtil;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 核心缓存计数工具类 (Cache Utils)
 * <p>
 * 负责全站核心统计数据（点赞、播放、评论等）的缓存管理。
 * 采用 <b>L1 Caffeine + L2 Redis + L3 DB</b> 三级缓存架构。
 * <p>
 * 核心策略：
 * 1. <b>多级缓存</b>：Caffeine 抗瞬时流量，Redis 抗分发流量，DB 兜底。
 * 2. <b>逻辑过期</b>：针对热点数据，采用逻辑过期 + 异步重建，实现“热点数据永不过期”，杜绝缓存击穿。
 * 3. <b>物理过期</b>：针对冷数据，设置 Redis 物理 TTL，自动清理不活跃数据，节省内存。
 * 4. <b>分布式锁</b>：针对冷启动（缓存未命中），使用 Redisson 互斥锁防止惊群效应。
 */
@Component
@Slf4j
public class StatsCacheManager {
    @Resource
    private VideoStatsMapper videoStatsMapper;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private ObjectMapper objectMapper;
    @Resource
    private CommentStatsMapper commentStatsMapper;
    @Resource
    private RedissonClient redissonClient;
    @Resource(name = "rebuildCacheThreadPoolExecutor")
    private ThreadPoolTaskExecutor rebuildCacheExecutor;
    @Resource
    private RedisLockUtil redisLockUtil;


    // 【L1 缓存】 Caffeine
    // 写入后 3 秒过期，抗瞬时超高并发读
    private final Cache<String, StatsInfo> l1ReadCache = Caffeine.newBuilder()
            .initialCapacity(100)
            .maximumSize(5000)
            .expireAfterWrite(3, TimeUnit.SECONDS)
            .build();

    /**
     * 查询统计数据入口（单条）
     */
    public StatsInfo queryStats(BizContentType bizType, Long bizId) {
        String viewKey = RedisKeyUtils.getKeyStatsView(bizType, bizId);

        // 1. 查 L1 (JVM 本地缓存)
        StatsInfo localData = l1ReadCache.getIfPresent(viewKey);
        if (localData != null) {
            return localData;
        }

        // 2. 查 L2 (Redis) + L3 (DB)
        StatsInfo remoteData = queryRedisAndRebuild(bizType, bizId, viewKey);

        // 3. 回填 L1
        if (remoteData != null) {
            l1ReadCache.put(viewKey, remoteData);
        }

        return remoteData;
    }

    /**
     * 查询统计数据入口（批量）
     */
    public Map<Long, StatsInfo> queryStatsBatch(BizContentType bizType, List<Long> bizIds) {
        if (bizIds == null || bizIds.isEmpty()) {
            return Collections.emptyMap();
        }
        // 去重，防止重复查询浪费资源
        List<Long> uniqueIds = bizIds.stream().distinct().collect(Collectors.toList());
        Map<Long, StatsInfo> resultMap = new HashMap<>();

        // =================================================================
        // 1. L1 批量查询 (Caffeine)
        // =================================================================
        // 构造 Cache Key 列表
        List<String> cacheKeys = uniqueIds.stream()
                .map(id -> RedisKeyUtils.getKeyStatsView(bizType, id))
                .collect(Collectors.toList());

        // Caffeine 自带的批量查询
        Map<String, StatsInfo> l1Hits = l1ReadCache.getAllPresent(cacheKeys);

        // 分离出 L1 命中和未命中的 ID
        List<Long> missL1Ids = new ArrayList<>();

        for (int i = 0; i < uniqueIds.size(); i++) {
            Long bizId = uniqueIds.get(i);
            String key = cacheKeys.get(i);

            StatsInfo data = l1Hits.get(key);
            if (data != null) {
                resultMap.put(bizId, data);
            } else {
                missL1Ids.add(bizId);
            }
        }

        // 如果全部命中 L1，直接返回，性能炸裂 (0 网络IO)
        if (missL1Ids.isEmpty()) {
            return resultMap;
        }

        // =================================================================
        // 2. L2 批量查询 (Redis Pipeline)
        // =================================================================
        Map<Long, StatsInfo> l2Result = queryRedisBatch(bizType, missL1Ids);

        // =================================================================
        // 3. 结果合并与 L1 回填
        // =================================================================
        for (Map.Entry<Long, StatsInfo> entry : l2Result.entrySet()) {
            Long bizId = entry.getKey();
            StatsInfo stats = entry.getValue();

            resultMap.put(bizId, stats);
            // 回填 L1 (这样下次刷新列表就不用查 Redis 了)
            String key = RedisKeyUtils.getKeyStatsView(bizType, bizId);
            l1ReadCache.put(key, stats);
        }

        return resultMap;
    }

    /**
     * 私有方法：Redis Pipeline 批量查询
     * 包含：Pipeline查询 + 逻辑过期检查 + 物理Miss识别
     */
    private Map<Long, StatsInfo> queryRedisBatch(BizContentType bizType, List<Long> bizIds) {
        List<InteractOperationType> opTypes = getSupportedOperations(bizType);
        // multiGet 需要的字段列表
        List<Object> hashKeys = opTypes.stream().map(RedisKeyUtils::getFieldStats).collect(Collectors.toList());

        // A. 使用 SessionCallback 执行 Pipeline (一次网络IO)
        List<Object> pipelineResults = stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
            @Override
            public Object execute(RedisOperations operations) throws DataAccessException {
                for (Long bizId : bizIds) {
                    String key = RedisKeyUtils.getKeyStatsView(bizType, bizId);
                    // 批量获取该 Key 下的所有统计字段
                    operations.opsForHash().multiGet(key, hashKeys);
                }
                return null;
            }
        });

        Map<Long, StatsInfo> resultMap = new HashMap<>();
        List<Long> physicalMissIds = new ArrayList<>(); // 记录物理过期的 ID

        // B. 解析 Pipeline 结果
        for (int i = 0; i < bizIds.size(); i++) {
            Long bizId = bizIds.get(i);
            Object resultObj = pipelineResults.get(i); // 这是 multiGet 的结果 (List<String>)

            // 判空：如果结果为 null 或空列表，说明 Key 不存在 (物理 Miss)
            if (resultObj == null || !(resultObj instanceof List) || ((List<?>) resultObj).isEmpty()) {
                physicalMissIds.add(bizId);
                continue;
            }

            List<?> fieldValues = (List<?>) resultObj;
            // 如果所有字段值都是 null，也视为 Key 不存在
            if (fieldValues.stream().allMatch(Objects::isNull)) {
                physicalMissIds.add(bizId);
                continue;
            }

            StatsInfo stats = new StatsInfo();
            boolean needAsyncRebuild = false;

            for (int j = 0; j < hashKeys.size(); j++) {
                String field = (String) hashKeys.get(j);
                Object valObj = fieldValues.get(j);
                needAsyncRebuild = handleQueryStatsInCache(field,valObj,stats);
            }
            resultMap.put(bizId, stats);

            // C. 触发异步重建 (热点数据续期)
            if (needAsyncRebuild) {
                rebuildAllStatsCacheByBizAndGetTargetCnt(bizType, bizId, true, true);
            }
        }

        // D. 处理物理 Miss (批量查 DB 并回写 Redis)
        if (!physicalMissIds.isEmpty()) {
            Map<Long, StatsInfo> dbData = rebuildBatchFromDb(bizType, physicalMissIds);
            resultMap.putAll(dbData);
        }

        return resultMap;
    }

    private boolean handleQueryStatsInCache(String field, Object valObj, StatsInfo stats) {
        boolean needAsyncRebuild = false;
        if (valObj != null) {
            try {
                String jsonStr = valObj.toString();
                RedisData<Long> data = objectMapper.readValue(jsonStr, new TypeReference<RedisData<Long>>() {});
                stats.setStatsInfoByField(field, data.getData());

                if (data.getExpireTime() < System.currentTimeMillis()) {
                    needAsyncRebuild = true;
                }
            } catch (Exception e) {
                needAsyncRebuild = true;
            }
        } else {
            needAsyncRebuild = true;
        }
        return needAsyncRebuild;
    }


    /**
     * 私有方法：批量查 DB 并 Pipeline 回写 Redis
     * 注意：列表页并发查库不加分布式锁，优先保证速度
     */
    private Map<Long, StatsInfo> rebuildBatchFromDb(BizContentType bizType, List<Long> bizIds) {
        // 1. 准备字段映射
        List<InteractOperationType> opTypes = getSupportedOperations(bizType);
        Map<String, String> fieldMapping = new HashMap<>();
        List<Object> incFields = new ArrayList<>(); // 增量字段名

        for (InteractOperationType op : opTypes) {
            String field = RedisKeyUtils.getFieldStats(op);
            fieldMapping.put(field, field + "_count");
            incFields.add(field);
        }

        // 2. 批量查 DB (基数)
        Map<Long, StatsInfo> resultCountMap;
        if (BizContentType.BIZ_VIDEO.equals(bizType)) {
            resultCountMap = batchQueryDb(videoStatsMapper, "video_id", bizIds, fieldMapping);
        } else if (BizContentType.BIZ_COMMENT.equals(bizType)) {
            resultCountMap = batchQueryDb(commentStatsMapper, "id", bizIds, fieldMapping);
        } else {
            return Collections.emptyMap();
        }

        // 3. 批量查 Redis Inc (增量) - 使用 Pipeline 减少 IO
        List<Object> incPipelineRes = stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
            @Override
            public Object execute(RedisOperations operations) throws DataAccessException {
                for (Long bizId : bizIds) {
                    String incKey = RedisKeyUtils.getKeyStatsInc(bizType, bizId);
                    operations.opsForHash().multiGet(incKey, incFields);
                }
                return null;
            }
        });

        // 4. 将增量合并到 DB 结果中
        for (int i = 0; i < bizIds.size(); i++) {
            Long bizId = bizIds.get(i);
            StatsInfo stats = resultCountMap.get(bizId);
            List<Object> oneBizIncVals = (List<Object>) incPipelineRes.get(i); // 单个 bizId 的所有增量字段值

            if (stats != null && oneBizIncVals != null && !oneBizIncVals.isEmpty()) {
                for (int j = 0; j < incFields.size(); j++) {
                    String field = (String) incFields.get(j);
                    Object valObj = oneBizIncVals.get(j);
                    long incVal = (valObj != null) ? Long.parseLong(valObj.toString()) : 0L;

                    // 获取 DB 值 (注意这里要确保 getstatsInfoByField 能取到之前 batchQueryDb 塞进去的值)
                    long dbVal = stats.getSnapshot().getOrDefault(field, 0L);

                    // 合并：Total = DB + Inc
                    stats.setStatsInfoByField(field, dbVal + incVal);
                }
            }
        }


        // 5. 批量回写 View Cache
        stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
            @Override
            public Object execute(RedisOperations operations) throws DataAccessException {
                for (Map.Entry<Long, StatsInfo> entry : resultCountMap.entrySet()) {
                    Long bizId = entry.getKey();
                    StatsInfo stats = entry.getValue();
                    String key = RedisKeyUtils.getKeyStatsView(bizType, bizId);

                    Map<String, String> hashToWrite = new HashMap<>();
                    stats.getSnapshot().forEach((field, val) -> {
                        RedisData<Long> redisData = new RedisData<>();
                        redisData.setData(val);
                        // 逻辑过期时间
                        redisData.setExpireTime(System.currentTimeMillis() + RedisKeyUtils.getExpireTimeStatsViewLogic());
                        try {
                            hashToWrite.put(field, objectMapper.writeValueAsString(redisData));
                        } catch (Exception e) {
                            log.error("Serialize failed", e); // 加日志
                        }
                    });

                    if (!hashToWrite.isEmpty()) {
                        operations.opsForHash().putAll(key, hashToWrite);
                        // 物理过期时间建议加随机值防止雪崩
                        operations.expire(key, RedisKeyUtils.getExpireTimeStatsViewPhysics() + new Random().nextInt(60), TimeUnit.SECONDS);
                    }
                }
                return null;
            }
        });

        return resultCountMap;
    }

    /**
     * 通用的批量 DB 查询方法 (基于 MyBatis-Plus)
     */
    /**
     * 【修改后】通用的批量 DB 查询方法 (兼容驼峰/下划线)
     */
    private <T> Map<Long, StatsInfo> batchQueryDb(BaseMapper<T> mapper, String idColumn, List<Long> ids, Map<String, String> fieldMapping) {
        if (ids.isEmpty()) return Collections.emptyMap();

        QueryWrapper<T> wrapper = new QueryWrapper<>();
        wrapper.in(idColumn, ids)
                // 强制指定 select 字段，确保 DB 只有这些列返回
                .select(idColumn + "," + String.join(",", fieldMapping.values()));

        List<Map<String, Object>> list = mapper.selectMaps(wrapper);

        Map<Long, StatsInfo> result = new HashMap<>();
        // 1. 初始化兜底
        for (Long id : ids) {
            result.put(id, new StatsInfo());
        }

        // 2. 填充数据
        for (Map<String, Object> row : list) {
            // ID 也可能遭遇驼峰问题 (video_id vs videoId)
            Object idObj = getValFromRowCompatible(row, idColumn);
            if (idObj == null) continue;

            Long id = Long.parseLong(idObj.toString());
            StatsInfo statItem = result.get(id);

            for (Map.Entry<String, String> entry : fieldMapping.entrySet()) {
                String redisField = entry.getKey();
                String dbCol = entry.getValue();    // e.g. "like_count"

                // 【核心修改点】使用兼容获取方法
                Object val = getValFromRowCompatible(row, dbCol);

                statItem.setStatsInfoByField(redisField, val != null ? Long.parseLong(val.toString()) : 0L);
            }
        }
        return result;
    }

    /**
     * 【新增辅助方法】兼容下划线和驼峰两种 Key
     */
    private Object getValFromRowCompatible(Map<String, Object> row, String underscoreCol) {
        // 1. 先尝试直接取 (下划线)
        if (row.containsKey(underscoreCol)) {
            return row.get(underscoreCol);
        }

        // 2. 如果取不到，尝试转驼峰后取 (like_count -> likeCount)
        String camelCol = underscoreToCamel(underscoreCol);
        if (row.containsKey(camelCol)) {
            return row.get(camelCol);
        }

        return null;
    }

    // 简单的下划线转驼峰工具
    private String underscoreToCamel(String str) {
        if (str == null || !str.contains("_")) return str;
        StringBuilder sb = new StringBuilder();
        boolean nextUpper = false;
        for (char c : str.toCharArray()) {
            if (c == '_') {
                nextUpper = true;
            } else {
                if (nextUpper) {
                    sb.append(Character.toUpperCase(c));
                    nextUpper = false;
                } else {
                    sb.append(c);
                }
            }
        }
        return sb.toString();
    }


    /**
     * 核心逻辑：Redis查询 + 逻辑过期检查 + Redisson互斥锁重建
     */
    private StatsInfo queryRedisAndRebuild(BizContentType bizType, Long bizId, String viewKey) {
        List<InteractOperationType> opTypes = getSupportedOperations(bizType);
        List<Object> hashKeys = opTypes.stream().map(RedisKeyUtils::getFieldStats).collect(Collectors.toList());

        // 设置最大等待时间 2秒
        long deadline = System.currentTimeMillis() + 2000;

        while (System.currentTimeMillis() < deadline) {
            // A. 批量查询 Redis
            List<Object> hashValues = stringRedisTemplate.opsForHash().multiGet(viewKey, hashKeys);

            // 判断 key 是否存在 (只要有一个字段非null，说明key存在)
            boolean isCacheExist = hashValues.stream().anyMatch(Objects::nonNull);

            // ================= Case 1: 缓存命中 (Hit) =================
            if (isCacheExist) {
                StatsInfo resultInfo = new StatsInfo();
                boolean needAsyncRebuild = false;

                for (int i = 0; i < hashValues.size(); i++) {
                    String field = (String) hashKeys.get(i);
                    Object jsonVal = hashValues.get(i);
                    needAsyncRebuild = handleQueryStatsInCache(field, jsonVal, resultInfo);
                }

                // 异步重建 (热点续期)
                if (needAsyncRebuild) {
                    rebuildAllStatsCacheByBizAndGetTargetCnt(bizType, bizId, true, true);
                }


                // 无论是否逻辑过期，先返回旧数据 (Availability优先)
                return resultInfo;
            }

            // ================= Case 2: 缓存未命中 (Miss/物理过期) =================
            // 使用 Redisson 分布式锁进行同步重建
            String lockKey = "lock:" + viewKey;
            RLock lock = redissonClient.getLock(lockKey);

            try {
                // tryLock(等待时间, 锁自动释放时间, 单位)
                // 等待 500ms，如果拿不到说明有人在建了；锁 10s 后自动释放防止死锁
                boolean isLocked = lock.tryLock(500, 10000, TimeUnit.MILLISECONDS);

                if (isLocked) {
                    try {
                        // Double Check (双重检查)
                        // 防止 A 拿到锁刚建好，B 排队拿到锁后又建一次
                        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(viewKey))) {
                            continue; // 跳过本次循环，下一次循环会在 A 步骤命中
                        }

                        // 同步查库重建 (这是唯一查库的地方)
                        return rebuildAllStatsCacheByBizAndGetTargetCnt(bizType, bizId, true, false);
                    } finally {
                        // 只有持有锁的线程才能解锁
                        if (lock.isHeldByCurrentThread()) {
                            lock.unlock();
                        }
                    }
                } else {
                    // 没拿到锁，说明有人在重建，稍微睡一下再重试
                    Thread.sleep(50);
                    continue;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.error("Redisson获取锁被中断", e);
                return new StatsInfo();
            }
        }

        // 超时兜底
        return new StatsInfo();
    }

    /**
     * 入口方法：路由分发
     */
    private StatsInfo rebuildAllStatsCacheByBizAndGetTargetCnt(BizContentType bizType, Long bizId, boolean isRebuildCache, boolean isAsync) {
        // 如果要求异步，并且需要重建缓存，则丢入线程池
        if (isAsync && isRebuildCache) {
            // 1. 【修正】Key 必须包含 bizType 和 bizId，确保针对同一个资源加锁
            String lockKey = "stats:rebuild:lock:" + bizType.getCode() + ":" + bizId;
            // 2. Value 建议用 RequestId 或 UUID，用于解锁时校验（如果你的 Util 支持）
            String lockVal = UUID.randomUUID().toString();

            // 3.只有第一个拿到锁的线程能提交任务，其他人直接跳过
            boolean isLocked = redisLockUtil.tryLock(lockKey, lockVal);

            if (isLocked) {
                try {
                    // 4. 【安全】提交任务必须包 try-catch，防止队列满抛异常炸毁主线程
                    CompletableFuture.runAsync(() -> {
                        try {
                            doRebuild(bizType, bizId, true);
                        } catch (Exception e) {
                            log.error("异步重建缓存执行异常 bizType:{} bizId:{}", bizType, bizId, e);
                        } finally {
                            // 5. 【闭环】任务跑完（无论成功失败），主动释放锁，让下一次重建能进来
                            redisLockUtil.unlock(lockKey, lockVal);
                        }
                    }, rebuildCacheExecutor);
                } catch (RejectedExecutionException e) {
                    // 6. 【兜底】如果队列满了提交失败，必须立即释放锁！否则 10秒内没人能重建
                    log.warn("异步重建队列已满，丢弃任务: {}", lockKey);
                    redisLockUtil.unlock(lockKey, lockVal);
                } catch (Exception e) {
                    log.error("异步提交未知异常", e);
                    redisLockUtil.unlock(lockKey, lockVal);
                }
            }

            // 异步模式直接返回空对象（或者旧缓存），不阻塞用户
            return new StatsInfo();
        }

        // 同步执行
        return doRebuild(bizType, bizId, isRebuildCache);
    }

    /**
     * 实际执行路由的方法
     */
    private StatsInfo doRebuild(BizContentType bizType, Long bizId, boolean isRebuildCache) {
        switch (bizType) {
            case BIZ_VIDEO:
                return customRebuildStatsCacheAndGetTargetCnt(videoStatsMapper, bizType, "video_id", bizId, isRebuildCache);
            case BIZ_COMMENT:
                return customRebuildStatsCacheAndGetTargetCnt(commentStatsMapper, bizType, "id", bizId, isRebuildCache);
            default:
                return new StatsInfo();
        }
    }

    private <T> StatsInfo customRebuildStatsCacheAndGetTargetCnt(BaseMapper<T> mapper, BizContentType bizType, String idColumn, Long bizId, boolean isRebuildCache) {
        List<InteractOperationType> opTypes = getSupportedOperations(bizType);
        if (opTypes.isEmpty()) return new StatsInfo();

        // 1. 准备元数据
        Map<String, String> fieldMapping = new HashMap<>();
        List<Object> redisIncFields = new ArrayList<>(); // 用于 Redis 批量查

        for (InteractOperationType op : opTypes) {
            String field = RedisKeyUtils.getFieldStats(op);
            fieldMapping.put(field, field + "_count");
            redisIncFields.add(field);
        }

        // 2. 【并行获取】DB数据 和 Redis增量数据
        // DB 查询
        StatsInfo dbCountMap = queryStatsInDbByBizTypeAndOperationType(
                mapper, idColumn, new ArrayList<>(fieldMapping.values()), bizId);

        // Redis 增量批量查询 (优化点：1次 IO 代替循环内的多次 IO)
        String incKey = RedisKeyUtils.getKeyStatsInc(bizType, bizId);
        List<Object> incValues = stringRedisTemplate.opsForHash().multiGet(incKey, redisIncFields);

        // 3. 计算与回写
        Map<String, String> viewCacheMap = new HashMap<>();
        StatsInfo resultMap = new StatsInfo(); // 【修改点】实例化对象而非 Map
        String viewKey = RedisKeyUtils.getKeyStatsView(bizType, bizId);

        int idx = 0;
        for (Map.Entry<String, String> entry : fieldMapping.entrySet()) {
            String field = entry.getKey();
            String dbColumn = entry.getValue();

            // 【注意】这里 dbCountMap 之前是 StatsInfo，需要确保 queryStatsInDb 方法也返回了 StatsInfo
            // 假设这里我们直接获取对应字段
            long dbCnt = dbCountMap.getSnapshot().getOrDefault(dbColumn, 0L);
            // 注意：如果 dbCountMap 的 Key 是带 _count 的，请统一转换逻辑

            Object incObj = incValues.get(idx++);
            long incCnt = (incObj != null) ? Long.parseLong(incObj.toString()) : 0L;

            long totalCnt = Math.max(0, dbCnt + incCnt);

            // 【修改点】填充 resultMap
            resultMap.setStatsInfoByField(field, totalCnt);

            // 准备 Redis 写入
            RedisData<Long> redisData = new RedisData<>();
            redisData.setData(totalCnt);
            redisData.setExpireTime(System.currentTimeMillis() + RedisKeyUtils.getExpireTimeStatsViewLogic());
            try {
                viewCacheMap.put(field, objectMapper.writeValueAsString(redisData));
            } catch (JsonProcessingException e) { }
        }

        // 4. 回写
        if (isRebuildCache && !viewCacheMap.isEmpty()) {
            stringRedisTemplate.opsForHash().putAll(viewKey, viewCacheMap);
            stringRedisTemplate.expire(viewKey, RedisKeyUtils.getExpireTimeStatsViewPhysics(), TimeUnit.SECONDS);
        }

        return resultMap;
    }

    /**
     * 辅助方法：定义不同业务类型支持的交互统计字段
     */
    private List<InteractOperationType> getSupportedOperations(BizContentType bizType) {
        if (BizContentType.BIZ_VIDEO.equals(bizType)) {
            return Arrays.asList(
                    InteractOperationType.OPERATION_LIKE,
                    InteractOperationType.OPERATION_COMMENT,
                    InteractOperationType.OPERATION_PLAY,
                    InteractOperationType.OPERATION_COLLECT,
                    InteractOperationType.OPERATION_DANMAKU
            );
        } else if (BizContentType.BIZ_COMMENT.equals(bizType)) {
            return Arrays.asList(
                    InteractOperationType.OPERATION_LIKE,
                    InteractOperationType.OPERATION_COMMENT
            );
        }
        return Collections.emptyList();
    }

    private <T> StatsInfo queryStatsInDbByBizTypeAndOperationType(BaseMapper<T> mapper, String idColumn, List<String> countColumns, Long bizId) {
        QueryWrapper<T> wrapper = new QueryWrapper<>();
        wrapper.eq(idColumn, bizId).select(String.join(",", countColumns));
        Map<String, Object> map = mapper.selectMaps(wrapper).stream().findFirst().orElse(null);

        StatsInfo result = new StatsInfo();
        for (String column : countColumns) {
            long dbCnt = 0L;
            if (map != null) {
                // 【修改点】这里也要用兼容方法，否则单条重建也会受驼峰配置影响
                Object val = getValFromRowCompatible(map, column);
                if (val != null) {
                    dbCnt = Long.parseLong(val.toString());
                }
            }
            result.setStatsInfoByField(column, dbCnt);
        }
        return result;
    }
}

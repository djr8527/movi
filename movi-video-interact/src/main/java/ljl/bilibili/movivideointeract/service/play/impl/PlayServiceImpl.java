package ljl.bilibili.movivideointeract.service.play.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.movicommonmq.service.MqSender;
import ljl.bilibili.movivideointeract.client.VideoClient;
import ljl.bilibili.movivideointeract.constant.InteractConstant;
import ljl.bilibili.movivideointeract.entity.play.VideoHistory;
import ljl.bilibili.movivideointeract.mapper.play.PlayMapper;
import ljl.bilibili.movivideointeract.model.RedisData;
import ljl.bilibili.movivideointeract.model.dto.VideoInfo;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.BizExceptionCode;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import ljl.bilibili.movivideointeract.model.message.HistoryDelMessage;
import ljl.bilibili.movivideointeract.model.message.HistoryMessage;
import ljl.bilibili.movivideointeract.model.response.play.*;
import ljl.bilibili.movivideointeract.service.play.PlayService;
import ljl.bilibili.movivideointeract.util.RedisKeyUtils;
import ljl.bilibili.movivideointeract.util.RedisLockUtil;
import ljl.bilibili.movivideointeract.util.StatLocalBuffer;
import ljl.bilibili.movivideointeract.util.VideoInfoCache;
import ljl.bilibili.util.DateTimeUtils;
import ljl.bilibili.util.LuaUtil;
import ljl.bilibili.util.PageResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 播放相关服务实现
 */
@Service
@Slf4j
public class PlayServiceImpl implements PlayService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private PlayMapper playMapper;
    @Resource
    private StatLocalBuffer statLocalBuffer;
    @Resource
    private MqSender mqSender;
    @Resource
    private VideoClient videoClient;
    @Resource(name = "savePlayHistoryScript")
    private DefaultRedisScript<Long> savePlayHistoryScript;
    @Resource
    private LuaUtil luaUtil;
    @Resource
    private TransactionTemplate transactionTemplate;
    @Resource
    private VideoInfoCache videoInfoCache;
    @Resource
    private RedisLockUtil redisLockUtil;
    @Autowired
    private ObjectMapper objectMapper;

    // 首页保留最近 20 条
    private static final long MAX_HOME_CACHE_SIZE = 20;

    // ==================== 播放上报 ====================

    /**
     * 上报播放
     * <p>
     * 实现要点：
     * 1. 防刷校验：Redis SETNX，Key = interaction:view:limit:{userId/IP}:{videoId}，TTL = 6h
     * 2. 有效播放：调用 StatLocalBuffer.increment(BIZ_VIDEO, OPERATION_PLAY, videoId, 1)
     * 3. 历史记录（仅登录用户）：
     * - ZADD 更新 Redis ZSet
     * - ZREMRANGEBYRANK 裁剪至100条
     * - 异步 Upsert MySQL（含视频快照信息）
     */
    @Override
    public ReportViewResponse reportView(Long userId, String clientIp, Long videoId, Integer progress) {
        log.info("reportView - userId: {}, clientIp: {}, videoId: {}, progress: {}", userId, clientIp, videoId, progress);
        String videoLimitKey;
        if (userId == null) {
            videoLimitKey = RedisKeyUtils.getKeyViewLimit(clientIp, videoId);
        } else {
            videoLimitKey = RedisKeyUtils.getKeyViewLimit(userId, videoId);
        }
        // 防刷校验
        Boolean isEffectivePlay = false;
        try {
            isEffectivePlay = stringRedisTemplate.opsForValue().setIfAbsent(
                    videoLimitKey,
                    userId == null ? clientIp : userId.toString(),
                    RedisKeyUtils.getExpireTimeViewLimit(),
                    TimeUnit.SECONDS);
        } catch (Exception e) {
            // 降级策略：这里保持 isEffectivePlay = false，即 Redis 挂了暂不计数，防止被攻击
            log.error("视频播放防刷Redis异常，降级为不计数: key={}", videoLimitKey, e);
        }

        // 有效播放
        if (Boolean.TRUE.equals(isEffectivePlay)) {
            statLocalBuffer.increment(BizContentType.BIZ_VIDEO, InteractOperationType.OPERATION_PLAY, videoId, 1);
        }

        // 异步历史记录
        if (userId != null) {
            Long id = IdWorker.getId();// 主键id
            Long viewTime = DateTimeUtils.toEpochMilli(LocalDateTime.now());

            // 先更 Redis ZSet (让用户立马能在"最近播放"列表看到，无需等待MQ)
            try {
                String historyKey = RedisKeyUtils.getKeyHistoryVideo(userId);
                String progressKey = RedisKeyUtils.getKeyPlayProgress(userId);
                // 即使 Lua 脚本失败，也不能影响下面的 MQ 发送，更不能影响接口返回
                luaUtil.executeScript(savePlayHistoryScript,
                        Arrays.asList(historyKey, progressKey),
                        videoId,
                        viewTime,
                        progress,
                        MAX_HOME_CACHE_SIZE,
                        RedisKeyUtils.getExpireTimeHistory());
            } catch (Exception e) {
                log.warn("历史记录Redis ZSet更新失败 (不影响落库): userId={}, videoId={}", userId, videoId, e);
            }

            // mq同步发送，异步落库历史记录
            HistoryMessage message = HistoryMessage.builder()
                    .id(id)
                    .userId(userId)
                    .videoId(videoId)
                    .progress(progress)
                    .viewTime(viewTime)
                    .build();
            try {
                mqSender.sendOneWay(
                        InteractConstant.ROCKETMQ_TOPIC_PLAY_HISTORY,
                        InteractConstant.ROCKETMQ_TAG_PLAY_HISTORY,
                        userId.toString(),
                        JSONUtil.toJsonStr(message));
            } catch (Exception e) {
                log.error("新增单条历史记录 MQ 发送失败: userId={}, videoId={}", userId, videoId, e);
                throw new BusinessException(BizExceptionCode.MQ_SEND_ERROR, "网络繁忙，删除失败");
            }
        }

        return ReportViewResponse.builder()
                .counted(isEffectivePlay)
                .build();
    }

    // ==================== 历史记录管理 ====================

    /**
     * 查询历史记录列表
     * <p>
     * 实现要点：
     * 1. 前20条从zset中查询，后面的直接从 MySQL 分页查询 t_video_history
     * 2. 条件：user_id = {userId} AND is_deleted = 0
     * 3. 排序：view_time DESC
     * 4. 利用冗余字段直接返回，无需关联视频表
     */
    @Override
    public PageResult<HistoryVideoResponse> getHistoryList(Long userId, Integer pageNum, Integer pageSize, boolean isHome) {
        log.info("getHistoryList - userId: {}, pageNum: {}, pageSize: {}", userId, pageNum, pageSize);
        // 首页
        if (isHome && pageNum == 1) {
            String redisKey = RedisKeyUtils.getKeyHistoryVideo(userId);
            Set<ZSetOperations.TypedTuple<String>> tuples = stringRedisTemplate.opsForZSet().reverseRangeByScoreWithScores(redisKey, 0, MAX_HOME_CACHE_SIZE - 1);
            if (CollUtil.isNotEmpty(tuples)) {
                return buildHomeResponse(userId, tuples);
            }

            log.info("首页历史记录缓存缺失，开始重建. userId: {}", userId);
            return rebuildHistoryCacheAndGet(userId, pageSize);
        }
        // 非首页（MySQL链路）
        Page<VideoHistory> page = new Page<>(pageNum, pageSize);
        Page<VideoHistory> pageResults = playMapper.selectPage(page, new LambdaQueryWrapper<VideoHistory>()
                .eq(VideoHistory::getUserId, userId)
                .eq(VideoHistory::getIsDeleted, 0)
                .orderByDesc(VideoHistory::getViewTime));
        Long total = pageResults.getTotal();
        List<HistoryVideoResponse> responses = BeanUtil.copyToList(pageResults.getRecords(), HistoryVideoResponse.class);
        return PageResult.of(responses, total);
    }


    private PageResult<HistoryVideoResponse> buildHomeResponse(Long userId, Set<ZSetOperations.TypedTuple<String>> tuples) {
        List<HistoryVideoResponse> responses = new ArrayList<>();
        List<Long> videoIds = new ArrayList<>();

        // 1. 第一轮循环：初始化列表，提取 ID
        for (ZSetOperations.TypedTuple<String> tuple : tuples) {
            Long videoId = Long.valueOf(tuple.getValue());
            long viewTimeScore = tuple.getScore().longValue(); // 获取时间戳

            // 注意：建议这里转成 Date，除非你的 DTO 字段就是 Long
            responses.add(HistoryVideoResponse.builder()
                    .viewTime(DateTimeUtils.fromEpochMilli(viewTimeScore)) // 【建议修改】转为 Date 对象
                    .videoId(videoId)
                    .build());
            videoIds.add(videoId);
        }

        // 2. 批量查询进度 (Pipeline)
        List<Object> hashFields = videoIds.stream()
                .map(String::valueOf)
                .collect(Collectors.toList());

        String keyPlayProgress = RedisKeyUtils.getKeyPlayProgress(userId); // 确保Key名正确
        // 返回的 list 顺序与入参 hashFields 严格一致
        List<Object> progressResults = stringRedisTemplate.opsForHash().multiGet(keyPlayProgress, hashFields);

        // 3. 第二轮循环：数据聚合 (Merge)
        for (int i = 0; i < videoIds.size(); i++) {
            Long videoId = videoIds.get(i);
            HistoryVideoResponse resp = responses.get(i); // 获取引用，直接修改即可，不需要 .set 回去

            // A. 处理进度 【修复 ClassCastException】
            Object progressObj = progressResults.get(i);
            int progress = 0;
            if (progressObj != null) {
                // StringRedisTemplate 返回的是 String，必须 parse
                progress = Integer.parseInt(progressObj.toString());
            }
            resp.setProgress(progress);

            // B. 处理视频详情 【修复 NPE】
            VideoInfo videoInfo = videoInfoCache.getVideoInfo(videoId);
            if (videoInfo != null) {
                // 建议手动 Set，比 BeanUtil 快且安全
                resp.setVideoTitle(videoInfo.getVideoTitle());
                resp.setVideoCover(videoInfo.getVideoCover());
                resp.setAuthorName(videoInfo.getAuthorName());
                // BeanUtil.copyProperties(videoInfo, resp); // 如果非要用这个也可以，但要保证不覆盖 ID 和 Time
            } else {
                // 视频不存在的处理兜底
                resp.setVideoTitle("视频已失效");
                resp.setVideoCover("default_deleted_cover.png");
            }
        }

        return PageResult.of(responses, (long) tuples.size());
    }

    /**
     * 缓存重建并返回
     * 触发场景：首页查询 Redis 为空（过期或冷用户）
     * 逻辑：查 DB Top20 -> 回写 Redis (ZSet+Hash) -> 返回 DTO
     */
    private PageResult<HistoryVideoResponse> rebuildHistoryCacheAndGet(Long userId, Integer pageSize) {
        log.info("开始重建首页历史记录缓存 - userId: {}", userId);

        // 1. 查 DB (查询最新的 20 条)
        // 注意：这里必须查出进度(progress)和冗余的视频信息(title/cover)，以便回写和返回
        List<VideoHistory> dbList = playMapper.selectList(
                new LambdaQueryWrapper<VideoHistory>()
                        .eq(VideoHistory::getUserId, userId)
                        .eq(VideoHistory::getIsDeleted, 0)
                        .orderByDesc(VideoHistory::getViewTime) // 按时间倒序
                        .last("LIMIT " + MAX_HOME_CACHE_SIZE)   // 只查前 20 条
        );

        // 2. 如果 DB 也没数据，直接返回空
        if (CollUtil.isEmpty(dbList)) {
            return PageResult.empty();
        }

        // 3. 异步/同步 回写 Redis (ZSet + Hash)
        // 这里使用 Pipeline 批量写入，耗时极短，建议同步执行以保证数据一致性
        String zsetKey = RedisKeyUtils.getKeyHistoryVideo(userId);
        String hashKey = RedisKeyUtils.getKeyPlayProgress(userId);

        stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
            @Override
            public Object execute(RedisOperations operations) throws DataAccessException {
                // a. 清理旧数据 (防止脏数据残留)
                operations.delete(Arrays.asList(zsetKey, hashKey));

                // b. 准备 Hash 数据 Map
                Map<String, String> progressMap = new HashMap<>();

                for (VideoHistory item : dbList) {
                    String videoIdStr = item.getVideoId().toString();

                    // 写入 ZSet: ID + 时间戳
                    // item.getViewTime() 如果是 LocalDateTime，需要转 long 时间戳
                    long score = item.getViewTime();
                    operations.opsForZSet().add(zsetKey, videoIdStr, score);

                    // 准备 Hash: ID + 进度
                    // 处理 progress 为 null 的情况
                    Integer progress = item.getProgress() == null ? 0 : item.getProgress();
                    progressMap.put(videoIdStr, progress.toString());
                }

                // c. 写入 Hash (HMSET)
                if (CollUtil.isNotEmpty(progressMap)) {
                    operations.opsForHash().putAll(hashKey, progressMap);
                }

                // d. 设置过期时间 (例如 7 天)
                operations.expire(zsetKey, RedisKeyUtils.getExpireTimeHistory(), TimeUnit.SECONDS);
                operations.expire(hashKey, RedisKeyUtils.getExpireTimeProgress(), TimeUnit.SECONDS);

                return null;
            }
        });

        // 4. 转换并返回结果
        // 因为是从 DB 查出来的，VideoHistory 实体里已经包含了 title, cover 等冗余字段
        // 所以直接 copy 即可，不需要再去查 VideoInfoCache
        List<HistoryVideoResponse> responses = dbList.stream().map(entity -> {
            HistoryVideoResponse resp = new HistoryVideoResponse();
            // 复制基础字段 (userId, videoId, videoTitle, videoCover, authorName 等)
            BeanUtil.copyProperties(entity, resp);
            // 单独处理可能类型不一致的字段 (假设 entity 的 viewTime 是 LocalDateTime)
            resp.setViewTime(DateTimeUtils.fromEpochMilli(entity.getViewTime()));
            // 进度
            resp.setProgress(entity.getProgress() == null ? 0 : entity.getProgress());
            return resp;
        }).collect(Collectors.toList());

        // 5. 截取分页 (虽然通常 pageSize 就是 20，但为了严谨截取一下)
        // 如果前端传 pageSize=10，这里虽然查了 20 条重建缓存，但只返回 10 条
        int limit = Math.min(responses.size(), pageSize);
        List<HistoryVideoResponse> pageList = responses.subList(0, limit);

        return PageResult.of(pageList, (long) responses.size());
    }


    @Override
    public DeleteHistoryResponse deleteHistory(Long userId, Long videoId) {
        log.info("deleteHistory - userId: {}, videoId: {}", userId, videoId);

        // 1. Redis 删除 (同步清理 ZSet 和 Hash)
        try {
            String zsetKey = RedisKeyUtils.getKeyHistoryVideo(userId);
            String hashKey = RedisKeyUtils.getKeyPlayProgress(userId); // 获取 Hash Key

            // 使用 Pipeline 批量执行，减少网络 RTT
            stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
                @Override
                public Object execute(RedisOperations operations) throws DataAccessException {
                    // a. 删除排序记录
                    operations.opsForZSet().remove(zsetKey, videoId.toString());
                    // b. 删除进度记录
                    operations.opsForHash().delete(hashKey, videoId.toString());
                    return null;
                }
            });
        } catch (Exception e) {
            // Redis 挂了不阻断，继续发 MQ
            log.warn("删除单条历史记录 Redis 操作失败: userId={}, videoId={}", userId, videoId, e);
        }

        // 2. 发 MQ (异步删库) - 保持不变
        HistoryDelMessage delMessage = HistoryDelMessage.builder()
                .userId(userId)
                .isClearAll(false)
                .videoIds(Collections.singletonList(videoId))
                .operationTime(System.currentTimeMillis())
                .build();

        try {
            mqSender.sendOneWay(
                    InteractConstant.ROCKETMQ_TOPIC_PLAY_HISTORY,
                    InteractConstant.ROCKETMQ_TAG_DELETE_PLAY_HISTORY,
                    userId.toString(),
                    JSONUtil.toJsonStr(delMessage));
        } catch (Exception e) {
            log.error("删除单条历史记录 MQ 发送失败: userId={}, videoId={}", userId, videoId, e);
            throw new BusinessException(BizExceptionCode.MQ_SEND_ERROR, "网络繁忙，删除失败");
        }

        return DeleteHistoryResponse.builder()
                .deleted(true)
                .build();
    }

    @Override
    public ClearHistoryResponse clearAllHistory(Long userId) {
        log.info("clearAllHistory - userId: {}", userId);

        String zsetKey = RedisKeyUtils.getKeyHistoryVideo(userId);
        String hashKey = RedisKeyUtils.getKeyPlayProgress(userId); // 获取 Hash Key
        long recordCount = 0L;

        // 1. Redis 删除 (同时删除 ZSet 和 Hash)
        try {
            // 先获取数量 (仅用于返回给前端展示，取 ZSet 的数量即可)
            Long size = stringRedisTemplate.opsForZSet().zCard(zsetKey);
            if (size != null) {
                recordCount = size;
            }

            // 直接删除两个 Key
            stringRedisTemplate.delete(Arrays.asList(zsetKey, hashKey));

        } catch (Exception e) {
            log.warn("清空历史记录 Redis 操作失败: userId={}, count={}", userId, recordCount, e);
        }

        // 2. 发 MQ (异步删库) - 保持不变
        HistoryDelMessage delMessage = HistoryDelMessage.builder()
                .userId(userId)
                .isClearAll(true)
                .operationTime(System.currentTimeMillis())
                .build();

        try {
            mqSender.sendOneWay(
                    InteractConstant.ROCKETMQ_TOPIC_PLAY_HISTORY,
                    InteractConstant.ROCKETMQ_TAG_DELETE_PLAY_HISTORY,
                    userId.toString(),
                    JSONUtil.toJsonStr(delMessage));
        } catch (Exception e) {
            log.error("清空历史记录 MQ 发送失败:userId={}, count={}", userId, recordCount, e);
            throw new BusinessException(BizExceptionCode.MQ_SEND_ERROR, "网络繁忙，删除失败");
        }

        return ClearHistoryResponse.builder()
                .deletedCount((int) recordCount)
                .build();
    }
    // ==================== 观看进度 ====================

    /**
     * 获取观看进度
     * <p>
     * 实现要点：
     * 1. 从 MySQL 查询 t_video_history
     * 2. 条件：user_id = {userId} AND video_id = {videoId} AND is_deleted = 0
     * 3. 有记录返回 progress 和 hasHistory=true
     * 4. 无记录返回 progress=0 和 hasHistory=false
     */
    @Override
    public VideoProgressResponse getProgress(Long userId, Long videoId) {
        log.info("getProgress - userId: {}, videoId: {}", userId, videoId);

        // 1. 构造查询条件
        LambdaQueryWrapper<VideoHistory> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(VideoHistory::getUserId, userId)
                .eq(VideoHistory::getVideoId, videoId)
                .eq(VideoHistory::getIsDeleted, 0)
                .orderByDesc(VideoHistory::getViewTime) // 防止脏数据有多条，取最新的
                .last("LIMIT 1");

        // 2. 执行查询
        VideoHistory history = playMapper.selectOne(queryWrapper);

        // 3. 构建返回结果
        if (history != null) {
            return VideoProgressResponse.builder()
                    .videoId(videoId)
                    .progress(history.getProgress() == null ? 0 : history.getProgress())
                    .hasHistory(true)
                    .build();
        }

        // 无记录
        return VideoProgressResponse.builder()
                .videoId(videoId)
                .progress(0)
                .hasHistory(false)
                .build();
    }

    // ==================== 播放量查询 ====================

    /**
     * 获取视频播放量
     * <p>
     * 实现要点：
     * 1. 优先从 Redis Hash 读取：HGET interaction:stats:view:biz_video:{videoId} play
     * 2. 缓存未命中时回源 MySQL 查询 t_video_stats
     * 3. 无记录返回 viewCount=0
     */
    @Override
    public ViewCountResponse getViewCount(Long videoId) {
        // 和点赞查询基本一致
        // // TODO: 实现获取视频播放量(Zset查询播放量)
        // //先查全量缓存，缓存未命中查db
        // String viewKey = RedisKeyUtils.getKeyStatsView(BizContentType.BIZ_VIDEO, videoId);
        // String incKey = RedisKeyUtils.getKeyStatsInc(BizContentType.BIZ_VIDEO, videoId);
        // String field = RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_PLAY);
        //
        // String lock = "lock:" + viewKey + ":" + field;
        //
        // // 设置最大重试时间 (例如 2000ms)，防止死锁等待
        // long deadline = System.currentTimeMillis() + 2000;
        // while (System.currentTimeMillis() < deadline) {
        //     if (!stringRedisTemplate.hasKey(viewKey)) {// key不存在，说明是冷数据物理过期/首次查询，需要同步重建缓存+重试
        //         String currentThread = Thread.currentThread().getName();
        //         if (redisLockUtil.tryLock(lock, currentThread)) {
        //             try {
        //                 // Double Check (双重检查)
        //                 // 防止线程B醒来后，线程A已经建好了，B重复查库
        //                 if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(viewKey))) {
        //                     continue;
        //                 }
        //
        //                 return rebuildLikeStatsCache(bizType, bizId, incKey, viewKey, field, true);
        //             } finally {
        //                 redisLockUtil.unlock(lock, currentThread);
        //             }
        //         } else {
        //             try {
        //                 Thread.sleep(50);
        //             } catch (InterruptedException e) {
        //                 Thread.currentThread().interrupt();
        //             }
        //         }
        //     } else {//key存在，则查询全量缓存
        //         Object jsonObj = stringRedisTemplate.opsForHash().get(viewKey, field);
        //         if (jsonObj == null) { //key存在但是field不存在（比如有点赞但是没有评论或者有评论没点赞过）
        //             asyncRebuild(bizId, bizType, lock, incKey, viewKey, field);
        //             return 0L;
        //         } else {
        //             String jsonStr = (String) jsonObj;
        //             try {
        //                 // 反序列化恢复泛型参数
        //                 RedisData<Long> redisData = objectMapper.readValue(
        //                         jsonStr,
        //                         new TypeReference<RedisData<Long>>() {
        //                         });
        //                 long now = System.currentTimeMillis();
        //                 if (redisData.getExpireTime() < now) { //过期，数据纠正，setnx抢锁异步重建缓存
        //                     asyncRebuild(bizId, bizType, lock, incKey, viewKey, field);
        //                 }
        //                 //抢锁成功或者失败都返回旧数据，等待缓存异步重建
        //                 return redisData.getData();
        //             } catch (JsonProcessingException e) {
        //                 log.error("反序列化缓存数据失败, key:{}, hashKey:{},bizId:{},bizType:{}", viewKey, field,bizId,bizType, e);
        //                 // 降级策略：如果解析失败，删除脏数据，并尝试同步重建（或者直接返回0等待下次重建）
        //                 stringRedisTemplate.opsForHash().delete(viewKey, field);
        //                 // 重试，触发重建
        //                 continue;
        //             }
        //         }
        //     }
        // }
        // // 如果循环结束还没返回，说明超时了
        // log.error("查询点赞超时 bizId:{},bizType:{}", bizId,bizType);
        // // 降级策略：返回 -1 提示前端重试
        // // return -1L;
        //
        //
        //
        log.info("getViewCount - videoId: {}", videoId);
        return ViewCountResponse.builder()
                .videoId(videoId)
                .viewCount(0L)
                .build();
    }

    @Override
    public void batchAddHistory(List<VideoHistory> list) {
        if (CollUtil.isEmpty(list)) {
            return;
        }
        playMapper.batchSaveOrUpdateHistory(list);
        log.debug("批量入库历史记录完成，条数: {}", list.size());
    }

    @Override
    public void batchDeleteHistory(List<HistoryDelMessage> list) {
        if (CollUtil.isEmpty(list)) {
            return;
        }
        transactionTemplate.executeWithoutResult(status -> {
            try {
                for (HistoryDelMessage delMessage : list) {
                    Long userId = delMessage.getUserId();
                    if (userId == null) continue;

                    if (Boolean.TRUE.equals(delMessage.getIsClearAll())) {
                        playMapper.clearUserHistory(userId);
                    } else if (CollUtil.isNotEmpty(delMessage.getVideoIds())) {
                        playMapper.deleteBatchIds(userId, delMessage.getVideoIds());
                    }
                }
            } catch (Exception e) {
                // 手动回滚事务
                status.setRollbackOnly();

                // 4.【修复日志】异常必须用 Error 级别，并传入 e 打印堆栈
                log.error("批量删除处理失败，已回滚，涉及批次大小: {}", list.size(), e);

                // 抛出异常，触发 RocketMQ 重试
                // (如果是代码逻辑错误如 NPE，其实重试也没用；如果是 DB 抖动，重试有用)
                throw new RuntimeException(e);
            }
        });

        log.debug("批量删除处理完成，涉及用户数: {}", list.size());
    }
}

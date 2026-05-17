package ljl.bilibili.movivideointeract.manager;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import ljl.bilibili.api.client.usercenter.UserFeignApi;
import ljl.bilibili.api.model.UserRelationDTO;
import ljl.bilibili.movivideointeract.entity.collect.UserVideoFavorite;
import ljl.bilibili.movivideointeract.entity.like.Like;
import ljl.bilibili.movivideointeract.mapper.collect.UserVideoFavoriteMapper;
import ljl.bilibili.movivideointeract.mapper.like.LikeMapper;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.DeletedStatus;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import ljl.bilibili.movivideointeract.util.RedisKeyUtils;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 核心缓存状态工具类
 * - 点赞状态管理
 * - 收藏状态管理
 * - 关注状态管理
 */
@Component
@Slf4j
public class StatusCacheManager {

    @Resource
    private LikeMapper likeMapper;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private UserVideoFavoriteMapper userVideoFavoriteMapper;
    @Resource
    private UserFeignApi userFeignApi;

    /**
     * 【通用入口】查询单个状态 (点赞/收藏)
     */
    public boolean getInteractStatus(Long userId, BizContentType bizType, InteractOperationType opType, Long bizId) {
        Map<Long, Boolean> result = getInteractStatusBatch(userId, bizType, opType, Collections.singletonList(bizId));
        return result.getOrDefault(bizId, false);
    }

    /**
     * 【通用入口】批量查询交互状态 (Pipeline + Top N 重建)
     * 适用于：点赞、收藏等只有 0/1 状态的交互
     *
     * @param opType  操作类型 (LIKE / COLLECT)
     * @param bizType 当前业务类型 (VIDEO / COMMENT) - 用于生成 Field 前缀
     */
    public Map<Long, Boolean> getInteractStatusBatch(Long userId, BizContentType bizType, InteractOperationType opType, List<Long> bizIds) {
        if (bizIds == null || bizIds.isEmpty()) return Collections.emptyMap();

        // 1. 游客处理
        if (userId == null) {
            Map<Long, Boolean> map = new HashMap<>();
            bizIds.forEach(id -> map.put(id, false));
            return map;
        }

        // 2. 生成 Redis Key (根据 opType 区分是点赞还是收藏)
        // 例如: interaction:status:like:1001 或 interaction:status:collect:1001
        String userStatusKey = RedisKeyUtils.getKeyStatus(opType, userId);

        // 3. Pipeline 查询 (完全复用原有逻辑)
        List<Object> pipelineResults = stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
            @Override
            public Object execute(RedisOperations operations) throws DataAccessException {
                operations.hasKey(userStatusKey);

                List<String> fields = bizIds.stream()
                        .map(id -> RedisKeyUtils.getFieldStatus(bizType, id))
                        .collect(Collectors.toList());
                operations.opsForHash().multiGet(userStatusKey, fields);
                return null;
            }
        });

        // 4. 解析结果
        Boolean keyExists = (Boolean) pipelineResults.get(0);
        List<Object> statusValues = (List<Object>) pipelineResults.get(1);

        // Case A: 缓存命中
        if (Boolean.TRUE.equals(keyExists)) {
            Map<Long, Boolean> resultMap = new HashMap<>();
            // 防御性判空
            if (statusValues == null) statusValues = Collections.nCopies(bizIds.size(), null);

            for (int i = 0; i < bizIds.size(); i++) {
                resultMap.put(bizIds.get(i), statusValues.get(i) != null);
            }
            return resultMap;
        }

        // Case B: 缓存丢失 -> 触发重建 (传入 opType)
        return rebuildInteractCache(userStatusKey, bizType, bizIds, userId, opType);
    }

    public Map<Long,Boolean> getRelationStatus(Long userId, List<Long> ids){
        if(ids==null || ids.isEmpty()){
            return Collections.emptyMap();
        }

        Map<Long,Boolean> resultMap = ids.stream().collect(Collectors.toMap(
                id->id,
                id->Boolean.FALSE,
                (o1,o2)->o1));

        try {
            Result<List<UserRelationDTO>> result = userFeignApi.getUserRelationById(userId, ids);
            if(result==null || result.getCode() != 200){
                log.warn("rpc查询用户关注状态失败, result: {}, ids: {}", result, ids);
                // 降级处理：返回空 map，即默认所有人都没关注，不影响主流程
                return resultMap;
            }

            List<UserRelationDTO> relationDTOS = result.getData();
            if(relationDTOS == null || relationDTOS.isEmpty()){
                return resultMap;
            }

            // 将 RPC 结果合并到 resultMap 中
            // 遍历远程结果，只更新存在的记录
            for (UserRelationDTO dto : relationDTOS) {
                // 假设 dto.getUserId() 返回的是我们传入的 id (被关注者ID)
                // 只有当 resultMap 包含这个 key 时才更新（安全起见），或者直接 put 覆盖
                if (resultMap.containsKey(dto.getUserId())) {
                    // 注意判空，防止 dto.getIsFollow() 为 null
                    resultMap.put(dto.getUserId(), Boolean.TRUE.equals(dto.getIsFollow()));
                }
            }
        } catch (Exception e) {
            log.error("rpc查询用户关注状态失败:,ids:{}",ids,e);
        }
        return resultMap;
    }

    /**
     * 【核心】通用重建缓存逻辑
     * 根据 opType 决定查哪张表，但写入 Redis 的逻辑是统一的
     */
    private Map<Long, Boolean> rebuildInteractCache(String key, BizContentType currentBizType, List<Long> bizIds, Long userId, InteractOperationType opType) {

        // 准备回写 Redis 的数据容器
        Map<String, String> cacheMap = new HashMap<>();
        // 占位符防穿透
        cacheMap.put("_default", "0");

        // 用于构建当前请求返回值的 Set
        Set<Long> returnSet = new HashSet<>();

        // =======================================================
        // 分支逻辑：根据操作类型查不同的 DB 表
        // =======================================================
        if (opType == InteractOperationType.OPERATION_LIKE) {
            // 1. 查点赞表 (Like) - 支持多种业务类型
            List<Like> likes = likeMapper.selectList(new LambdaQueryWrapper<Like>()
                    .select(Like::getTargetId, Like::getTargetType)
                    .eq(Like::getUserId, userId)
                    .orderByDesc(Like::getCreateTime)
                    .last("LIMIT 5000"));

            for (Like like : likes) {
                // 生成通用 Field (e.g. "v:1001")
                String field = RedisKeyUtils.getFieldStatus(like.getTargetType(), like.getTargetId());
                cacheMap.put(field, "1");

                // 如果 DB 里的记录类型 == 当前请求的类型，加入返回集合
                if (Objects.equals(like.getTargetType(), currentBizType)) {
                    returnSet.add(like.getTargetId());
                }
            }

        } else if (opType == InteractOperationType.OPERATION_COLLECT) {
            // 2. 查收藏表 (UserVideoFavorite - 去重表)
            // 注意：收藏目前只有视频业务，所以默认 targetType = VIDEO
            List<UserVideoFavorite> favorites = userVideoFavoriteMapper.selectList(
                    new LambdaQueryWrapper<UserVideoFavorite>()
                            .select(UserVideoFavorite::getVideoId)
                            .eq(UserVideoFavorite::getUserId, userId)
                            .eq(UserVideoFavorite::getIsDeleted, DeletedStatus.NOT_DELETED.getCode()) // 只查未删除的
                            .orderByDesc(UserVideoFavorite::getCreateTime)
                            .last("LIMIT 5000"));

            for (UserVideoFavorite fav : favorites) {
                // 生成通用 Field (强制指定为 VIDEO 类型)
                String field = RedisKeyUtils.getFieldStatus(BizContentType.BIZ_VIDEO, fav.getVideoId());
                cacheMap.put(field, "1");

                // 如果当前请求的是视频业务，加入返回集合
                if (currentBizType == BizContentType.BIZ_VIDEO) {
                    returnSet.add(fav.getVideoId());
                }
            }
        }

        // =======================================================
        // 统一写入 Redis
        // =======================================================
        stringRedisTemplate.opsForHash().putAll(key, cacheMap);
        // 随机过期时间 (3-7天)
        long ttl = RedisKeyUtils.getExpireTimeStatus() + (long) (Math.random() * 36000);
        stringRedisTemplate.expire(key, ttl, TimeUnit.SECONDS);

        // 构建返回值
        Map<Long, Boolean> resultMap = new HashMap<>();
        for (Long bizId : bizIds) {
            resultMap.put(bizId, returnSet.contains(bizId));
        }
        return resultMap;
    }
}

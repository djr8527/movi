package ljl.bilibili.userservice.service.user_center.follow.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import ljl.bilibili.api.model.UserRelationDTO;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.userservice.entity.Follow;
import ljl.bilibili.userservice.entity.User;
import ljl.bilibili.userservice.entity.UserInfo;
import ljl.bilibili.userservice.mapper.FollowMapper;
import ljl.bilibili.userservice.mapper.UserInfoMapper;
import ljl.bilibili.userservice.model.dto.IdCount;
import ljl.bilibili.userservice.model.response.follow.FollowStatResponse;
import ljl.bilibili.userservice.model.response.follow.IdolOrFansListResponse;
import ljl.bilibili.userservice.service.user_center.follow.FollowService;
import ljl.bilibili.userservice.util.ObjectStorageUrlUtil;
import ljl.bilibili.util.DateTimeUtils;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.util.LuaUtil;
import ljl.bilibili.util.PageResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.connection.RedisStringCommands;
import org.springframework.data.redis.core.*;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.types.Expiration;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static ljl.bilibili.userservice.constant.UserConstant.*;
import static ljl.bilibili.userservice.enums.UserErrorCode.ALREADY_FOLLOW;

/**
 * 关注功能
 */
@Slf4j
@Service
public class FollowServiceImpl implements FollowService {
    @Resource
    private FollowMapper followMapper;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private DefaultRedisScript<Long> incrIfExistsScript;

    @Resource
    private DefaultRedisScript<Long> decrIfPositiveScript;

    @Resource
    private DefaultRedisScript<Long> addIdolIfExistsScript;

    @Resource
    private DefaultRedisScript<Long> addFansIfExistsScript;

    @Resource
    private DefaultRedisScript<Long> removeIdolIfExistsScript;

    @Resource
    private DefaultRedisScript<Long> removeFansIfExistsScript;

    @Resource
    private LuaUtil luaUtil;

    @Autowired
    private UserInfoMapper userInfoMapper;

    @Override
    public void follow(Long followerId, Long followingId) {
        // 判重 -> 入库 -> 缓存 -> 发消息
        Follow follow = new Follow();
        follow.setFansId(followerId);
        follow.setIdolId(followingId);

        try {
            followMapper.insert(follow);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ALREADY_FOLLOW);
        }

        // 新增关注成员,关注列表通常较少，可以直接用redis保存,同时用自增脚本记录粉丝数量
        String idolKey = IDOL_KEY_PREFIX + followerId;
        luaUtil.executeScript(addIdolIfExistsScript, Collections.singletonList(idolKey), System.currentTimeMillis(), followingId, EXPIRE_TIME_COLL + RandomUtil.randomInt(0, 3600));

        String idolCountKey = IDOL_COUNT_KEY_PREFIX + followerId;
        luaUtil.executeScript(incrIfExistsScript, Collections.singletonList(idolCountKey), EXPIRE_TIME_CNT + RandomUtil.randomInt(0, 300));

        // 粉丝列表可能存在大key，把redis搞爆，只存数量，新增关注数量,lua脚本先检查后自增，保证2个操作的原子性
        String fansCountKey = FANS_COUNT_KEY_PREFIX + followingId;
        luaUtil.executeScript(incrIfExistsScript, Collections.singletonList(fansCountKey), EXPIRE_TIME_CNT + RandomUtil.randomInt(0, 300));

        // 用redis队列只保存最近1000个粉丝列表，其余的去db查
        String fansRecentlyKey = FANS_RECENTLY_KEY_PREFIX + followingId;
        luaUtil.executeScript(addFansIfExistsScript, Collections.singletonList(fansRecentlyKey), System.currentTimeMillis(), followerId, EXPIRE_TIME_COLL + RandomUtil.randomInt(0, 3600), FOLLOWER_SHOW_THRESH + RandomUtil.randomInt(0, 3600));
        // todo 发送关注消息通知
    }

    @Override
    public void unFollow(Long followerId, Long followingId) {
        int rows = followMapper.delete(new LambdaQueryWrapper<Follow>().eq(Follow::getFansId, followerId).eq(Follow::getIdolId, followingId));
        if (rows <= 0) {
            return;
        }
        // 将following id从关注列表移除
        String idolKey = IDOL_KEY_PREFIX + followerId;
        luaUtil.executeScript(removeIdolIfExistsScript, Collections.singletonList(idolKey), followingId, EXPIRE_TIME_COLL + RandomUtil.randomInt(0, 3600));

        // idol count 自减1
        String idolCountKey = IDOL_COUNT_KEY_PREFIX + followerId;
        luaUtil.executeScript(decrIfPositiveScript, Collections.singletonList(idolCountKey), EXPIRE_TIME_CNT + RandomUtil.randomInt(0, 300));

        // following id对应的粉丝数量自减1
        String fansCountKey = FANS_COUNT_KEY_PREFIX + followingId;
        luaUtil.executeScript(decrIfPositiveScript, Collections.singletonList(fansCountKey), EXPIRE_TIME_CNT + RandomUtil.randomInt(0, 300));

        // 将follower id从 fans list中移除，如果存在的话
        String fansRecentlyKey = FANS_RECENTLY_KEY_PREFIX + followingId;
        luaUtil.executeScript(removeFansIfExistsScript, Collections.singletonList(fansRecentlyKey), followerId, EXPIRE_TIME_COLL + RandomUtil.randomInt(0, 3600));
        // todo
    }

    /**
     * 通用分页查询方法 (关注/粉丝列表)
     *
     * @param userId             当前查询的用户ID
     * @param page               页码
     * @param size               每页大小
     * @param redisKeyPrefix     Redis Key 前缀
     * @param isIdolList         true=查关注列表, false=查粉丝列表
     * @param dbQueryField       DB查询条件字段 (查关注: Follow::getFansId, 查粉丝: Follow::getIdolId)
     * @param idExtractor        ID提取器 (关注: Follow::getIdolId, 粉丝: Follow::getFansId)
     * @param rebuildDataFetcher 缓存重建数据的获取逻辑 (这是最灵活的部分)
     */
    private PageResult<IdolOrFansListResponse> queryListGeneric(
            Long userId, int page, int size,
            String redisKeyPrefix,
            boolean isIdolList,
            SFunction<Follow, ?> dbQueryField,
            Function<Follow, Long> idExtractor,
            Supplier<List<Follow>> rebuildDataFetcher
    ) {
        // -------------------------------------------------------
        // 1. 查 Redis
        // -------------------------------------------------------
        long start = (long) (page - 1) * size;
        long end = start + size - 1;
        String redisKey = redisKeyPrefix + userId;

        Long total = stringRedisTemplate.opsForZSet().zCard(redisKey);
        Set<ZSetOperations.TypedTuple<String>> tuples = stringRedisTemplate
                .opsForZSet().reverseRangeWithScores(redisKey, start, end);

        if (CollUtil.isNotEmpty(tuples)) {
            List<Long> ids = new ArrayList<>();
            Map<Long, LocalDateTime> timeMap = new HashMap<>();
            for (ZSetOperations.TypedTuple<String> tuple : tuples) {
                Long id = Long.parseLong(Objects.requireNonNull(tuple.getValue()));
                ids.add(id);
                timeMap.put(id, DateTimeUtils.fromScore(tuple.getScore()));
            }

            // 双重校验：防止 ZCard 有值但 Range 为空的情况
            if (CollUtil.isNotEmpty(ids)) {
                return new PageResult<>(total, buildUserResponses(userId, ids, timeMap, isIdolList));
            }
        }

        // -------------------------------------------------------
        // 2. 缓存失效，查 DB
        // -------------------------------------------------------
        Page<Follow> pageParam = new Page<>(page, size);
        LambdaQueryWrapper<Follow> wrapper = new LambdaQueryWrapper<>();
        // 差异点1：查询条件不同 (where fans_id = ? OR where idol_id = ?)
        wrapper.eq(dbQueryField, userId);
        wrapper.orderByDesc(Follow::getCreateTime);

        IPage<Follow> resultPage = followMapper.selectPage(pageParam, wrapper);
        List<Follow> records = resultPage.getRecords();

        if (CollUtil.isEmpty(records)) {
            return PageResult.empty();
        }

        // 差异点2：提取 ID 不同 (getUserId OR getFansId)
        List<Long> ids = records.stream().map(idExtractor).collect(Collectors.toList());

        // 提取时间 Map
        Map<Long, LocalDateTime> timeMap = records.stream().collect(Collectors.toMap(
                idExtractor,
                Follow::getCreateTime,
                (k1, k2) -> k1
        ));

        // -------------------------------------------------------
        // 3. 异步重建缓存
        // -------------------------------------------------------
        // 差异点3：重建数据的查询逻辑不同 (全量 OR Top 1000)
        CompletableFuture.runAsync(() -> {
            try {
                List<Follow> rebuildData = rebuildDataFetcher.get();
                rebuildZsetCache(redisKey, rebuildData, isIdolList);
            } catch (Exception e) {
                log.error("列表缓存异步重建失败 uid={} key={}", userId, redisKey, e);
            }
        });

        return new PageResult<>(resultPage.getTotal(), buildUserResponses(userId, ids, timeMap, isIdolList));
    }

    @Override
    public PageResult<IdolOrFansListResponse> getIdolList(Long userId, int page, int size) {
        return queryListGeneric(
                userId, page, size,
                IDOL_KEY_PREFIX,
                true, // isIdolList
                Follow::getFansId, // DB查询条件：where fans_id = userId
                Follow::getIdolId, // ID提取：提取 idol_id
                // 重建逻辑：查全量关注
                () -> followMapper.selectList(new LambdaQueryWrapper<Follow>().eq(Follow::getFansId, userId))
        );
    }

    @Override
    public PageResult<IdolOrFansListResponse> getFansList(Long userId, int page, int size) {
        return queryListGeneric(
                userId, page, size,
                FANS_RECENTLY_KEY_PREFIX,
                false, // isIdolList
                Follow::getIdolId, // DB查询条件：where idol_id = userId
                Follow::getFansId, // ID提取：提取 fans_id
                // 重建逻辑：只查最近 1000 个粉丝
                () -> followMapper.selectList(new LambdaQueryWrapper<Follow>()
                        .eq(Follow::getIdolId, userId)
                        .orderByDesc(Follow::getCreateTime) // 记得粉丝也要排个序，取最新的1000个
                        .last("limit " + FOLLOWER_SHOW_THRESH))
        );
    }

    /**
     * 通用 ZSet 重建
     *
     * @param isIdolList true=关注列表(取IdolId), false=粉丝列表(取FansId)
     */
    private void rebuildZsetCache(String redisKey, List<Follow> records, boolean isIdolList) {
        if (CollUtil.isEmpty(records)) return;
        Set<ZSetOperations.TypedTuple<String>> tuples = new HashSet<>();
        for (Follow follow : records) {
            // ✅ 修正 2：根据类型动态取 ID
            Long targetId = isIdolList ? follow.getIdolId() : follow.getFansId();
            Double score = Double.valueOf(DateTimeUtils.toEpochMilli(follow.getCreateTime()));
            tuples.add(new DefaultTypedTuple<>(String.valueOf(targetId), score));
        }
        stringRedisTemplate.opsForZSet().add(redisKey, tuples);
        stringRedisTemplate.expire(redisKey, EXPIRE_TIME_COLL + RandomUtil.randomInt(0, 3600), TimeUnit.SECONDS);
    }


    // 拼装关注列表用户数据
    private List<IdolOrFansListResponse> buildUserResponses(Long userId, List<Long> ids, Map<Long, LocalDateTime> followTimeMap, boolean isIdolList) {
        List<UserInfo> userInfoList = userInfoMapper.selectBatchIds(ids);
        Map<Long, UserInfo> userInfoMap = userInfoList.stream().collect(Collectors.toMap(
                UserInfo::getUserId,
                Function.identity(),
                (k1, k2) -> k1
        ));

        // 查询ids关注数量
        Map<Long, Long> idolCountMap = getCountBatchGeneric(ids, IDOL_COUNT_KEY_PREFIX,
                missingList -> followMapper.getIdolCount(missingList));
        Map<Long, Long> fansCountMap = getCountBatchGeneric(ids, FANS_COUNT_KEY_PREFIX,
                missingList -> followMapper.getFansCount(missingList));

        boolean isSelf = UserContext.getUserId().equals(userId);
        Map<Long, Boolean> isFollowMap = Collections.emptyMap();
        if (!isIdolList || !isSelf) {
            // 只有看别人的列表时，才需要检查"我"是否关注了这些人
            isFollowMap = checkIsFollowBatch(UserContext.getUserId(), ids).stream().collect(
                    Collectors.toMap(
                            UserRelationDTO::getUserId,
                            UserRelationDTO::getIsFollow,
                            (o1,o2)->o1));

        }

        // 4.组装数据（查自己 or 查其他人 redis）
        Map<Long, Boolean> finalIsFollowMap = isFollowMap;
        return ids.stream().map(idolId -> {
            UserInfo userInfo = userInfoMap.get(idolId);

            // 可能关注表存在，但是用户注销了，导致数据不一致，需要进行判断
            if (userInfo == null) {
                return null;
            }
            // 封装数据
            IdolOrFansListResponse response = new IdolOrFansListResponse();
            response.setNickName(userInfo.getNickName());
            response.setUserId(IdUtil.encode(userInfo.getUserId()));
            response.setAvatar(ObjectStorageUrlUtil.generateAvatarUrl(userInfo.getAvatar()));
            response.setIntro(userInfo.getIntro());
            response.setIdolCount(idolCountMap.get(userInfo.getUserId()));
            response.setFansCount(fansCountMap.get(userInfo.getUserId()));
            if (isIdolList && isSelf) {//查自己
                response.setFollow(true);
            } else {//查其他人
                response.setFollow(finalIsFollowMap.get(userInfo.getUserId()));
            }

            response.setCreateTime(followTimeMap.get(idolId));
            return response;
        }).filter(Objects::nonNull).collect(Collectors.toList());
    }

    @Override
    public FollowStatResponse getFollowStat(Long userId) {
        FollowStatResponse response = new FollowStatResponse();

        String idolCntKey = IDOL_COUNT_KEY_PREFIX + userId;
        String fansCntKey = FANS_COUNT_KEY_PREFIX + userId;

        List<String> keys = Arrays.asList(idolCntKey, fansCntKey);
        List<String> results = stringRedisTemplate.opsForValue().multiGet(keys);

        Long idolCnt = processCount(results.get(0), userId, true);
        Long fansCnt = processCount(results.get(1), userId, false);

        response.setIdolCount(idolCnt);
        response.setFansCount(fansCnt);
        return response;
    }

    //获取关注数量 or 粉丝数量
    private Long processCount(String cacheVal, Long userId, boolean isIdolCnt) {
        // 1.缓存命中
        if (StrUtil.isNotBlank(cacheVal)) {
            return Long.parseLong(cacheVal);
        }
        // 2.缓存失效查询DB
        Long cnt = 0L;
        List<IdCount> idCount = isIdolCnt ?
                followMapper.getIdolCount(Collections.singletonList(userId)) :
                followMapper.getFansCount(Collections.singletonList(userId));
        if (!idCount.isEmpty()) {
            cnt = idCount.get(0).getCount();
        }
        // 3. 重建缓存
        String redisKey = (isIdolCnt ? IDOL_COUNT_KEY_PREFIX : FANS_COUNT_KEY_PREFIX) + userId;
        stringRedisTemplate.opsForValue().setIfAbsent(redisKey, cnt.toString(), EXPIRE_TIME_CNT + RandomUtil.randomInt(0, 300), TimeUnit.SECONDS);
        return cnt;
    }

    // 1. 保留这个作为核心通用方法
    @Override
    public List<UserRelationDTO> checkIsFollowBatch(Long currentUserId, List<Long> targetIds) {
        List<UserRelationDTO> userRelationDTOList = new ArrayList<>();
        if (CollUtil.isEmpty(targetIds)) {
            return userRelationDTOList;
        }

        // 1. 查 Redis 是否存在 Key (防穿透)
        String idolKey = IDOL_KEY_PREFIX + currentUserId;
        Boolean hasKey = stringRedisTemplate.hasKey(idolKey);

        // Case A: 缓存命中 -> 走 Pipeline 极速查询
        if (Boolean.TRUE.equals(hasKey)) {
            List<Object> redisResults = stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
                @Override
                public Object execute(RedisOperations operations) throws DataAccessException {
                    for (Long targetId : targetIds) {
                        operations.opsForZSet().score(idolKey, targetId.toString());
                    }
                    return null;
                }
            });


            for (int i = 0; i < targetIds.size(); i++) {
                userRelationDTOList.add(
                        new UserRelationDTO(targetIds.get(i), redisResults.get(i) != null));
            }
            // ✅ 建议：顺手续期
            stringRedisTemplate.expire(idolKey, EXPIRE_TIME_COLL, TimeUnit.SECONDS);
            return userRelationDTOList;
        }

        // Case B: 缓存未命中 -> 降级查 DB (只查增量) + 异步全量重建
        // 1. 同步查 DB
        List<Follow> currentNeedFollows = followMapper.selectList(new LambdaQueryWrapper<Follow>()
                .select(Follow::getIdolId)
                .eq(Follow::getFansId, currentUserId)
                .in(Follow::getIdolId, targetIds));

        Set<Long> dbFollowSet = currentNeedFollows.stream()
                .map(Follow::getIdolId)
                .collect(Collectors.toSet());

        // 2. 组装返回值
        for (Long targetId : targetIds) {
            userRelationDTOList.add(
                    new UserRelationDTO(targetId, dbFollowSet.contains(targetId)));
        }

        // 3. 异步全量重建
        CompletableFuture.runAsync(() -> {
            try {
                List<Follow> allFollows = followMapper.selectList(new LambdaQueryWrapper<Follow>()
                        .eq(Follow::getFansId, currentUserId));
                rebuildZsetCache(idolKey, allFollows, true);
            } catch (Exception e) {
                log.error("异步重建关注缓存失败 uid={}", currentUserId, e);
            }
        });

        return userRelationDTOList;
    }

    @Override
    public UserRelationDTO checkIsFollowBatch(Long currentUserId, Long targetId) {
        return checkIsFollowBatch(currentUserId, Collections.singletonList(targetId)).get(0);
    }

    /**
     * 通用批量获取计数
     *
     * @param ids                目标ID集合
     * @param redisPrefix        Redis前缀
     * @param dbFallbackFunction DB查询函数 (兜底逻辑)
     */
    private Map<Long, Long> getCountBatchGeneric(List<Long> ids, String redisPrefix, Function<List<Long>, List<IdCount>> dbFallbackFunction) {
        // 1. MultiGet Redis
        List<String> keys = ids.stream().map(id -> redisPrefix + id).collect(Collectors.toList());
        List<String> results = stringRedisTemplate.opsForValue().multiGet(keys);

        // 2. 解析 & 找出 missing
        Map<Long, Long> resultMap = new HashMap<>();
        List<Long> missingIds = new ArrayList<>();

        for (int i = 0; i < ids.size(); i++) {
            String val = results.get(i);
            if (StrUtil.isBlank(val)) {
                missingIds.add(ids.get(i));
            } else {
                resultMap.put(ids.get(i), Long.parseLong(val));
            }
        }

        if (missingIds.isEmpty()) return resultMap;

        // 3. 调用函数式接口查 DB (解耦了 Mapper 的具体调用)
        List<IdCount> dbCounts = dbFallbackFunction.apply(missingIds);

        Map<Long, Long> dbMap = dbCounts.stream().collect(Collectors.toMap(IdCount::getId, IdCount::getCount));

        // 4. 补 0 并合并
        for (Long id : missingIds) {
            dbMap.putIfAbsent(id, 0L);
        }
        resultMap.putAll(dbMap);

        // 5. 异步重建
        CompletableFuture.runAsync(() -> rebuildIdCount(redisPrefix, dbMap));

        return resultMap;
    }

    // 重建粉丝数量 or 关注数量的redis缓存
    private void rebuildIdCount(String redisKeyPrefix, Map<Long, Long> idCntMap) {
        stringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
                    for (Map.Entry<Long, Long> entry : idCntMap.entrySet()) {
                        byte[] keyBytes = (redisKeyPrefix + entry.getKey()).getBytes();
                        byte[] valBytes = entry.getValue().toString().getBytes();
                        connection.set(
                                keyBytes,
                                valBytes,
                                Expiration.seconds(EXPIRE_TIME_CNT + RandomUtil.randomInt(0, 300)),
                                RedisStringCommands.SetOption.SET_IF_ABSENT);
                    }
                    return null;
                }
        );
    }
}

package ljl.bilibili.userservice.service.user_center.follow.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.exception.SystemException;
import ljl.bilibili.userservice.entity.Follow;
import ljl.bilibili.userservice.entity.UserInfo;
import ljl.bilibili.userservice.mapper.FollowMapper;
import ljl.bilibili.userservice.mapper.UserInfoMapper;
import ljl.bilibili.userservice.model.dto.IdCount;
import ljl.bilibili.userservice.model.response.follow.FollowStatResponse;
import ljl.bilibili.userservice.model.response.follow.IdolOrFansListResponse;
import ljl.bilibili.userservice.service.user_center.follow.FollowService;
import ljl.bilibili.util.LuaUtil;
import ljl.bilibili.util.DateTimeUtils;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.util.PageResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.connection.RedisStringCommands;
import org.springframework.data.redis.core.DefaultTypedTuple;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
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
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static ljl.bilibili.enums.SystemCode.REBUILD_REDIS_ID_CNT_FAIL;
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
    @Transactional(rollbackFor = Exception.class)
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
    @Transactional(rollbackFor = Exception.class)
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

    @Override
    public PageResult<IdolOrFansListResponse> getIdolList(Long userId, int page, int size) {
        // 1.先查 redis
        // Redis 下标从 0 开始
        long start = (long) (page - 1) * size;
        long end = start + size - 1;
        String idolKey = IDOL_KEY_PREFIX + userId;
        // 按照时间倒序取出相应页数的数据
        Set<ZSetOperations.TypedTuple<String>> tuples = stringRedisTemplate
                .opsForZSet().reverseRangeWithScores(idolKey, start, end);
        Long total = stringRedisTemplate.opsForZSet().zCard(idolKey);
        if (!CollUtil.isEmpty(tuples)) {
            List<Long> ids = new ArrayList<>();
            Map<Long, LocalDateTime> followTimeMap = new HashMap<>();

            for (ZSetOperations.TypedTuple<String> tuple : tuples) {
                LocalDateTime createTime = DateTimeUtils.fromScore(tuple.getScore());
                Long followingId = Long.parseLong(Objects.requireNonNull(tuple.getValue()));
                ids.add(followingId);
                followTimeMap.put(followingId, createTime);
            }

            if (CollUtil.isEmpty(ids)) {
                return PageResult.empty();
            }
            return new PageResult<>(total, buildUserResponses(userId, ids, followTimeMap, true));
        }
        // 2.未命中，则查库
        Page<Follow> pageParam = new Page<>(page, size);
        LambdaQueryWrapper<Follow> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Follow::getFansId, userId).orderByDesc(Follow::getCreateTime);
        IPage<Follow> resultPage = followMapper.selectPage(pageParam, wrapper);
        // 2.取出关注列表的ids
        List<Follow> records = resultPage.getRecords();
        if (CollUtil.isEmpty(records)) {
            return PageResult.empty();
        }
        // 3.根据ids批量查询关注用户的信息
        List<Long> ids = records.stream()
                .map(Follow::getIdolId)
                .collect(Collectors.toList());
        Map<Long, LocalDateTime> followTimeMap = records.stream().collect(Collectors.toMap(
                Follow::getIdolId,
                Follow::getCreateTime,
                (k1, k2) -> k1));
        // 4.缓存异步重建
        // 查出所有的关注者
        List<Follow> allIdols = followMapper.selectList(new LambdaQueryWrapper<Follow>().eq(Follow::getFansId, userId));
        CompletableFuture.runAsync(() -> rebuildZsetCache(idolKey, allIdols, true));
        return new PageResult<>(resultPage.getTotal(), buildUserResponses(userId, ids, followTimeMap, true));
    }

    @Override
    public PageResult<IdolOrFansListResponse> getFansList(Long userId, int page, int size) {
        // 查redis
        long start = (long) (page - 1) * size;
        long end = start + size - 1;
        String fansKey = FANS_RECENTLY_KEY_PREFIX + userId;
        Long total = stringRedisTemplate.opsForZSet().zCard(fansKey);
        Set<ZSetOperations.TypedTuple<String>> tuples = stringRedisTemplate.opsForZSet().reverseRangeWithScores(fansKey, start, end);
        // 缓存存在
        if (!CollUtil.isEmpty(tuples)) {
            List<Long> ids = new ArrayList<>();
            Map<Long, LocalDateTime> followTimeMap = new HashMap<>();
            for (ZSetOperations.TypedTuple<String> tuple : tuples) {
                Long id = Long.parseLong(Objects.requireNonNull(tuple.getValue()));
                followTimeMap.put(id, DateTimeUtils.fromScore(tuple.getScore()));
                ids.add(id);
            }

            if (CollUtil.isEmpty(ids)) {
                return PageResult.empty();
            }
            return new PageResult<>(total, buildUserResponses(userId, ids, followTimeMap, false));
        }
        // 缓存失效，查db
        Page<Follow> pageParam = new Page<>(page, size);
        LambdaQueryWrapper<Follow> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Follow::getIdolId, userId).orderByDesc(Follow::getCreateTime);
        Page<Follow> resultPage = followMapper.selectPage(pageParam, wrapper);
        List<Follow> records = resultPage.getRecords();
        if (CollUtil.isEmpty(records)) {
            return PageResult.empty();
        }
        List<Long> ids = records.stream().map(Follow::getFansId).collect(Collectors.toList());
        Map<Long, LocalDateTime> followTimeMap = records.stream().collect(Collectors.toMap(
                Follow::getFansId,
                Follow::getCreateTime,
                (k1, k2) -> k1)
        );
        // 4.缓存异步重建
        // 查出前1000个粉丝
        List<Follow> top_1000_fans = followMapper.selectList(new LambdaQueryWrapper<Follow>().eq(Follow::getIdolId, userId).last("limit " + FOLLOWER_SHOW_THRESH));
        CompletableFuture.runAsync(() -> rebuildZsetCache(fansKey, top_1000_fans, false));
        return new PageResult<>(resultPage.getTotal(), buildUserResponses(userId, ids, followTimeMap, false));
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
        Map<Long, Long> idolCountMap = getIdCountMap(ids, IDOL_COUNT_KEY_PREFIX);
        Map<Long, Long> fansCountMap = getIdCountMap(ids, FANS_COUNT_KEY_PREFIX);

        boolean isSelf = UserContext.getUserId().equals(userId);
        Map<Long, Boolean> isFollowMap = Collections.emptyMap();
        if (!isIdolList || !isSelf) {
            // 只有看别人的列表时，才需要检查"我"是否关注了这些人
            isFollowMap = getIsFollowMap(ids);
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
            // todo 组装url
            response.setAvatar(userInfo.getAvatar());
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

    @Override
    public Map<Long, Boolean> checkIsFollowBatch(Long currentUserId, List<Long> targetIds) {
        Map<Long, Boolean> result = new HashMap<>();
        if (CollUtil.isEmpty(targetIds)) {
            return result;
        }

        // 查redis是否存在key
        String idolKey = IDOL_KEY_PREFIX + currentUserId;
        Boolean hasKey = stringRedisTemplate.hasKey(idolKey);
        // 不存在则查询DB
        if (Boolean.FALSE.equals(hasKey)) {
            List<Follow> records = followMapper.selectList(new LambdaQueryWrapper<Follow>().eq(Follow::getFansId, currentUserId));
            Set<Long> idolIds = records.stream().map(Follow::getIdolId).collect(Collectors.toSet());

            for (Long targetId : targetIds) {
                if (idolIds.contains(targetId)) {
                    result.put(targetId, true);
                } else {
                    result.put(targetId, false);
                }
            }
            // 异步重建缓存
            CompletableFuture.runAsync(() -> rebuildZsetCache(idolKey, records, true));
            return result;
        }
        // 存在则查询redis
        Long count = stringRedisTemplate.opsForZSet().zCard(idolKey);
        if (count != null && count == 0) {
            for (Long targetId : targetIds) {
                result.put(targetId, false);
            }
            return result;
        }

        List<Object> redisResults = stringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            byte[] keyBytes = idolKey.getBytes();
            for (Long targetId : targetIds) {
                byte[] valBytes = targetId.toString().getBytes();
                connection.zScore(keyBytes, valBytes);
            }
            return null;
        });

        for (int i = 0; i < targetIds.size(); i++) {
            Long id = targetIds.get(i);
            result.put(id, redisResults.get(i) != null);
        }
        return result;
    }

    // 获取用户列表中的用户的粉丝数或者关注数
    private Map<Long, Long> getIdCountMap(List<Long> ids, String redisKeyPrefix) {
        List<String> keys = ids.stream()
                .map(x -> redisKeyPrefix + x)
                .collect(Collectors.toList());
        // 批量查询redis
        List<String> cntList = stringRedisTemplate.opsForValue().multiGet(keys);
        //缓存未命中的id
        List<Long> missingIds = new ArrayList<>();
        // id count结果集
        Map<Long, Long> resultMap = new HashMap<>();
        for (int i = 0; i < ids.size(); i++) {
            Long id = ids.get(i);
            String cnt = cntList != null ? cntList.get(i) : null;
            if (StrUtil.isBlank(cnt)) {//未命中缓存
                missingIds.add(id);
            } else {
                resultMap.put(id, Long.parseLong(cnt));
            }
        }
        // 如果全命中了，直接返回
        if (missingIds.isEmpty()) {
            return resultMap;
        }

        // 针对未命中的id查询db,根据rediskey，判断是查询粉丝数量还是关注数量
        List<IdCount> idCounts;
        if (redisKeyPrefix.contains("idol")) {
            idCounts = followMapper.getIdolCount(missingIds);
        } else if (redisKeyPrefix.contains("fans")) {
            idCounts = followMapper.getFansCount(missingIds);
        } else {
            throw new SystemException(REBUILD_REDIS_ID_CNT_FAIL);
        }
        Map<Long, Long> idCntMap = idCounts.stream().collect(Collectors.toMap(
                IdCount::getId,
                IdCount::getCount,
                (k1, k2) -> k1
        ));
        // 补充关注数=0的缓存
        for (Long missingId : missingIds) {
            idCntMap.putIfAbsent(missingId, 0L);
        }
        resultMap.putAll(idCntMap);
        // 异步重建关注功能的数量缓存
        CompletableFuture.runAsync(() -> rebuildIdCount(redisKeyPrefix, idCntMap));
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

    private Map<Long, Boolean> getIsFollowMap(List<Long> ids) {
        String idolKey = IDOL_KEY_PREFIX + UserContext.getUserId();
        List<Object> results = stringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            byte[] keyBytes = idolKey.getBytes();
            for (Long id : ids) {
                connection.zScore(keyBytes, String.valueOf(id).getBytes());
            }
            return null;
        });

        return IntStream.range(0, results.size())
                .boxed()
                .collect(Collectors.toMap(
                        ids::get,
                        i -> {
                            Object res = results.get(i);
                            return res != null;
                        },
                        (k1, k2) -> k1
                ));
    }
}

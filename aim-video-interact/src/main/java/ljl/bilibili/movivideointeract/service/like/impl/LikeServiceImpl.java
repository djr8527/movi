package ljl.bilibili.movivideointeract.service.like.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
// import ljl.bilibili.client.notice.SendNoticeClient;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.movicommonmq.service.MqSender;
import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.movivideointeract.entity.mirror.MirrorVideoInfo;
import ljl.bilibili.movivideointeract.entity.mirror.MirrorUserInfo;
import ljl.bilibili.movivideointeract.mapper.mirror.MirrorVideoInfoMapper;
import ljl.bilibili.movivideointeract.mapper.mirror.MirrorUserInfoMapper;
import ljl.bilibili.movivideointeract.entity.like.Like;
import ljl.bilibili.movivideointeract.mapper.like.LikeMapper;
import ljl.bilibili.movivideointeract.model.message.LikeMessage;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.BizExceptionCode;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import ljl.bilibili.movivideointeract.model.enums.OpType;
import ljl.bilibili.movivideointeract.model.response.like.LikeInfoResponse;
import ljl.bilibili.movivideointeract.model.response.like.RecentLikeVideoResponse;
import ljl.bilibili.movivideointeract.service.like.LikeService;
import ljl.bilibili.movivideointeract.facade.CacheFacade;
import ljl.bilibili.movivideointeract.model.dto.StatsInfo;
import ljl.bilibili.movivideointeract.util.ContentAuthorCache;
import ljl.bilibili.movivideointeract.util.RedisKeyUtils;
import ljl.bilibili.movivideointeract.util.StatLocalBuffer;
import ljl.bilibili.util.DateTimeUtils;
import ljl.bilibili.util.LuaUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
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
    private MirrorVideoInfoMapper mirrorVideoInfoMapper;
    @Resource
    private MirrorUserInfoMapper mirrorUserInfoMapper;
    @Resource
    private MinioProperties minioProperties;
    @Resource
    private ContentAuthorCache contentAuthorCache;
    @Resource
    private LuaUtil luaUtil;
    @Resource
    private CacheFacade cacheFacade;

    @Resource
    private StatLocalBuffer statLocalBuffer;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource(name = "checkInteractStatusScript")
    private DefaultRedisScript<Long> checkLikeStatusScript;
    @Resource(name = "addIfExistScript")
    private DefaultRedisScript<Long> addIfExistScript;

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
                OpType.OP_EXECUTION.getCode(),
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
                OpType.OP_CANCEL.getCode(),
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
        return cacheFacade.getInteractStatusSingleton(userId, bizType, InteractOperationType.OPERATION_LIKE, bizId);
    }

    @Override
    public long getLikeInfo(Long userId, Long bizId, BizContentType bizType) {
        StatsInfo stats = cacheFacade.getStatsSingleton(bizType, bizId);
        return stats != null && stats.getLikeCount() != null ? stats.getLikeCount() : 0L;
    }

    @Override
    public Map<Long, LikeInfoResponse> getLikeInfoBatch(Long userId, BizContentType bizType, List<Long> bizIds) {
        Map<Long, LikeInfoResponse> resultMap = new HashMap<>(bizIds.size());

        // 1. 批量查询点赞状态 (StatusCacheManager 内部处理 userId 为 null 的游客场景)
        Map<Long, Boolean> statusMap = cacheFacade.getInteractStatusBatch(userId, bizType, InteractOperationType.OPERATION_LIKE, bizIds);

        // 2. 批量查询点赞计数
        Map<Long, StatsInfo> statsMap = cacheFacade.getStatsBatch(bizType, bizIds);

        // 3. 合并结果
        for (Long bizId : bizIds) {
            LikeInfoResponse response = new LikeInfoResponse();
            response.setLiked(Boolean.TRUE.equals(statusMap.get(bizId)));
            StatsInfo stats = statsMap.get(bizId);
            response.setLikeCount(stats != null && stats.getLikeCount() != null ? stats.getLikeCount() : 0L);
            resultMap.put(bizId, response);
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
        // >100条查询db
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

    @Override
    public List<RecentLikeVideoResponse> getRecentLikeVideos(Long userId, int page, int pageSize, Long lastTime) {
        // 1. 查询点赞记录（需要 targetId + createTime）
        LambdaQueryWrapper<Like> wrapper = new LambdaQueryWrapper<Like>()
                .eq(Like::getUserId, userId)
                .eq(Like::getTargetType, BizContentType.BIZ_VIDEO)
                .orderByDesc(Like::getCreateTime)
                .last("LIMIT " + pageSize);
        if (lastTime != null) {
            LocalDateTime cursorTime = DateTimeUtils.fromEpochMilli(lastTime);
            wrapper.lt(Like::getCreateTime, cursorTime);
        }
        List<Like> likes = likeMapper.selectList(wrapper);
        if (likes.isEmpty()) {
            return Collections.emptyList();
        }

        // 2. 批量查询视频镜像信息
        List<Long> videoIds = likes.stream().map(Like::getTargetId).collect(Collectors.toList());
        List<MirrorVideoInfo> videoInfos = mirrorVideoInfoMapper.selectBatchIds(videoIds);
        Map<Long, MirrorVideoInfo> videoMap = videoInfos.stream()
                .collect(Collectors.toMap(MirrorVideoInfo::getVideoId, v -> v, (a, b) -> a));

        // 3. 批量查询作者信息
        Set<Long> authorIds = videoInfos.stream()
                .map(MirrorVideoInfo::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, MirrorUserInfo> authorMap = Collections.emptyMap();
        if (!authorIds.isEmpty()) {
            List<MirrorUserInfo> authors = mirrorUserInfoMapper.selectBatchIds(authorIds);
            authorMap = authors.stream()
                    .collect(Collectors.toMap(MirrorUserInfo::getUserId, a -> a, (a, b) -> a));
        }

        // 4. 组装响应
        String coverEndpoint = minioProperties.getEndpoint() + "/" + minioProperties.getBucket().getCover() + "/";
        Map<Long, MirrorUserInfo> finalAuthorMap = authorMap;
        return likes.stream().map(like -> {
            MirrorVideoInfo video = videoMap.get(like.getTargetId());
            RecentLikeVideoResponse.RecentLikeVideoResponseBuilder builder = RecentLikeVideoResponse.builder()
                    .videoId(like.getTargetId())
                    .likeTime(like.getCreateTime());
            if (video != null) {
                builder.videoTitle(video.getTitle())
                        .videoCover(video.getCoverUrl() != null && video.getCoverUrl().startsWith("http")
                                ? video.getCoverUrl() : coverEndpoint + video.getCoverUrl())
                        .length(video.getDuration())
                        .status(video.getStatus());
                MirrorUserInfo author = finalAuthorMap.get(video.getUserId());
                if (author != null) {
                    builder.authorName(author.getNickName());
                }
            }
            return builder.build();
        }).collect(Collectors.toList());
    }

}

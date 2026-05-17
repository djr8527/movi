package ljl.bilibili.movivideointeract.service.comment.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import ljl.bilibili.enums.BusinessCode;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.movicommonmq.service.MqSender;
import ljl.bilibili.movivideointeract.constant.InteractConstant;
import ljl.bilibili.movivideointeract.entity.comment.Comment;
import ljl.bilibili.movivideointeract.entity.comment.CommentContent;
import ljl.bilibili.movivideointeract.facade.CacheFacade;
import ljl.bilibili.movivideointeract.mapper.comment.CommentContentMapper;
import ljl.bilibili.movivideointeract.mapper.comment.CommentMapper;
import ljl.bilibili.movivideointeract.mapper.stats.CommentStatsMapper;
import ljl.bilibili.movivideointeract.model.dto.*;
import ljl.bilibili.movivideointeract.model.enums.*;
import ljl.bilibili.movivideointeract.model.message.CommentMessage;
import ljl.bilibili.movivideointeract.model.response.comment.CommentPublishResponse;
import ljl.bilibili.movivideointeract.model.response.comment.CommentResponse;
import ljl.bilibili.movivideointeract.service.comment.CommentService;
import ljl.bilibili.movivideointeract.util.CommentScoreUtil;
import ljl.bilibili.movivideointeract.util.ContentAuthorCache;
import ljl.bilibili.movivideointeract.util.RedisKeyUtils;
import ljl.bilibili.movivideointeract.util.RedisLockUtil;
import ljl.bilibili.util.DateTimeUtils;
import ljl.bilibili.util.PageResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.DataType;
import org.springframework.data.redis.core.*;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 评论
 */
@Service
@Slf4j
public class CommentServiceImpl implements CommentService {
    @Resource
    private CommentMapper commentMapper;
    @Resource
    private ContentAuthorCache contentAuthorCache;
    @Resource
    private MqSender mqSender;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private RedisLockUtil redisLockUtil;
    @Resource
    private CommentStatsMapper commentStatsMapper;
    @Resource
    private CommentContentMapper commentContentMapper;
    @Resource
    private CacheFacade cacheFacade;
    @Resource(name = "buildCommentResponsePoolExecutor")
    private ThreadPoolTaskExecutor buildCommentResponsePoolExecutor;
    @Autowired
    private MinioProperties minioProperties;

    /**
     * 发布评论
     *
     * @param userId   用户id
     * @param videoId  视频id
     * @param topId    根评论id
     * @param parentId 父评论id
     * @param content  评论内容
     * @return 评论id
     */
    @Override
    public CommentPublishResponse publishComment(Long userId, Long videoId, Long topId, Long parentId, String content) {
        if (userId == null) {
            throw new BusinessException(BusinessCode.NOT_LOGIN);
        }

        // topId与parentId一致性校验
        Long finalTopId;
        if (parentId == 0) {
            // 根评论，topId必须为0或null
            if (topId != null && topId != 0) {
                throw new BusinessException(BusinessCode.METADATA_ERROR, "根评论的topId必须为0");
            }
            finalTopId = 0L;
        } else {
            // 子评论，需要校验topId
            if (topId == null || topId == 0) {
                // 如果topId未提供，需要查询parentId对应的topId
                finalTopId = commentMapper.getTopIdByParentId(parentId);
                if (finalTopId == null) {
                    throw new BusinessException(BusinessCode.COMMENT_NOT_EXIST, "父评论不存在");
                }
            } else {
                // 如果topId已提供，需要校验其与parentId的一致性
                Long expectedTopId = commentMapper.getTopIdByParentId(parentId);
                if (expectedTopId == null) {
                    throw new BusinessException(BusinessCode.COMMENT_NOT_EXIST, "父评论不存在");
                }
                if (!topId.equals(expectedTopId)) {
                    throw new BusinessException(BusinessCode.METADATA_ERROR, "topId与parentId不一致");
                }
                finalTopId = topId;
            }
        }

        Long commentId = IdWorker.getId();//评论主键id,雪花算法生成
        Long replyToUserId = contentAuthorCache.getAuthorId(
                parentId == 0 ? BizContentType.BIZ_VIDEO : BizContentType.BIZ_COMMENT,
                parentId == 0 ? videoId : parentId);

        LocalDateTime now = LocalDateTime.now();
        String msgKey = commentId + InteractConstant.ROCKETMQ_TAG_COMMENT;
        CommentMessage message = CommentMessage.builder()
                .commentId(commentId)
                .videoId(videoId)
                .topId(finalTopId)
                .parentId(parentId)
                .userId(userId)
                .replyToUserId(replyToUserId)
                .content(content)
                .createTime(now)
                .build();

        //异步插入mq评论记录
        try {
            mqSender.sendSync(
                    InteractConstant.ROCKETMQ_TOPIC_COMMENT,
                    InteractConstant.ROCKETMQ_TAG_COMMENT,
                    msgKey,
                    message
            );
        } catch (Exception e) {
            log.error("回复MQ发送失败，已回滚: userId={}, videoId={}，parentId={},topId={}", userId, videoId, parentId, topId, e);
            // 抛出异常,告诉前端操作失败
            throw new BusinessException(BizExceptionCode.MQ_SEND_ERROR, "网络抖动，请重试");
        }
        return new CommentPublishResponse(commentId);
    }

    /**
     * 删除评论
     *
     * @param userId    用户id
     * @param commentId 评论id
     * @param videoId   视频id
     */
    @Override
    public void deleteComment(Long userId, Long commentId, Long videoId) {
        if (userId == null) {
            throw new BusinessException(BusinessCode.NOT_LOGIN);
        }

        Comment comment = commentMapper.selectById(commentId);

        if (comment == null) {
            throw new BusinessException(BusinessCode.COMMENT_NOT_EXIST);
        }

        if (!comment.getVideoId().equals(videoId)) {
            throw new BusinessException(BusinessCode.METADATA_ERROR, "评论元数据有误");
        }

        if (!comment.getUserId().equals(userId)) {
            throw new BusinessException(BusinessCode.NO_PERMISSION, "无权删除该评论");
        }

        // 校验评论状态，如果已删除则抛出异常
        if (comment.getStatus() == CommentStatus.LOGIC_DELETE) {
            throw new BusinessException(BusinessCode.COMMENT_NOT_EXIST, "评论已删除");
        }

        String msgKey = commentId + InteractConstant.ROCKETMQ_TAG_UNCOMMENT;
        CommentMessage message = CommentMessage.builder()
                .commentId(commentId)
                .videoId(videoId)
                .topId(comment.getTopId())
                .parentId(comment.getParentId())
                .userId(userId)
                .build();
        //异步插入mq评论记录
        try {
            mqSender.sendSync(
                    InteractConstant.ROCKETMQ_TOPIC_COMMENT,
                    InteractConstant.ROCKETMQ_TAG_UNCOMMENT,
                    msgKey,
                    message
            );
        } catch (Exception e) {
            log.error("回复MQ发送失败，已回滚: userId={}, videoId={}，commentId={}", userId, videoId, commentId, e);
            // 抛出异常,告诉前端操作失败
            throw new BusinessException(BizExceptionCode.MQ_SEND_ERROR, "网络抖动，请重试");
        }
    }

    /**
     * 查询根评论（楼中楼）
     *
     * @param userId     用户id
     * @param videoId    视频id
     * @param topId      根评论id =0查询根评论列表 >0查询根评论的回复列表
     * @param sortedType 排序类型 0-热门榜 1-最新榜
     * @param cursor     游标
     * @param pageSize   分页大小
     * @return 评论分页结果
     */
    @Override
    public PageResult<CommentResponse> getCommentsBatch(Long userId, Long videoId, Long topId, RankType sortedType, Double lastScore, Long cursor, Integer pageSize) {
        if (RankType.HOT.equals(sortedType)) { //热度榜
            return topId == 0 ?
                    customHandleQueryHotComments(userId, BizContentType.BIZ_VIDEO, videoId, lastScore, pageSize) :
                    customHandleQueryHotComments(userId, BizContentType.BIZ_COMMENT, topId, lastScore, pageSize);
        } else {//最新榜
            return topId == 0 ?
                    customHandleQueryLatestComments(userId, BizContentType.BIZ_VIDEO, videoId, cursor, pageSize) :
                    customHandleQueryLatestComments(userId, BizContentType.BIZ_COMMENT, topId, cursor, pageSize);
        }
    }

    private PageResult<CommentResponse> customHandleQueryHotComments(Long userId, BizContentType bizType, Long bizId, Double lastScore, Integer pageSize) {
        // 根据（上一次最后一条数据）的游标member，首页cursor==0 or null查询pageSize条数据返回
        String redisKey, shadowKey;
        if (BizContentType.BIZ_VIDEO.equals(bizType)) {
            redisKey = RedisKeyUtils.getKeyTopHotComment(bizId);
            shadowKey = RedisKeyUtils.getKeyTopShadowHotComment(bizId);
        } else if (BizContentType.BIZ_COMMENT.equals(bizType)) {
            redisKey = RedisKeyUtils.getKeySubHotComment(bizId);
            shadowKey = RedisKeyUtils.getKeySubShadowHotComment(bizId);
        } else {
            return PageResult.empty();
        }

        int offset = (lastScore == null || lastScore == 0) ? 0 : 1;
        double max = (lastScore == null || lastScore == 0) ? Double.MAX_VALUE : lastScore;

        if (!stringRedisTemplate.hasKey(redisKey)) {//是否物理过期
            //setnx抢锁
            String lockKey = BizContentType.BIZ_VIDEO.equals(bizType) ?
                    "Top-hot-comments-physics-expire" + bizId :
                    "Sub-hot-comments-physics-expire" + bizId;

            String lockVal = Thread.currentThread().getName();

            long deadline = System.currentTimeMillis() + 2000;
            while (System.currentTimeMillis() < deadline) {
                boolean isLock = redisLockUtil.tryLock(lockKey, lockVal);
                if (isLock) {
                    try {
                        // 双重校验
                        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(redisKey))) {
                            DataType dcType = stringRedisTemplate.type(redisKey);
                            if (DataType.STRING.equals(dcType)) {
                                return PageResult.empty();
                            }
                            Long total = stringRedisTemplate.opsForZSet().zCard(redisKey);
                            Set<ZSetOperations.TypedTuple<String>> pageTuples = stringRedisTemplate.opsForZSet().reverseRangeByScoreWithScores(
                                    redisKey,
                                    0,
                                    max,
                                    offset,
                                    pageSize
                            );

                            List<Long> commentIds = pageTuples.stream()
                                    .map(ZSetOperations.TypedTuple::getValue)
                                    .filter(v -> v != null && !"null".equals(v))
                                    .map(Long::valueOf)
                                    .collect(Collectors.toList());
                            List<CommentResponse> pageList = buildCommentResponseList(userId, commentIds, BizContentType.BIZ_VIDEO.equals(bizType));
                            return PageResult.of(pageList, total);
                        } else {
                            //查询db快速返回lite数据
                            List<CommentResponse> pageList =
                                    customRebuildHotCommentsCacheLite(userId, bizId, bizType, pageSize);
                            // ✓ 检查key类型，避免String类型的占位符干扰
                            DataType type = stringRedisTemplate.type(redisKey);
                            Long total = DataType.STRING.equals(type) ? 0L : stringRedisTemplate.opsForZSet().zCard(redisKey);
                            //异步重建根评论热榜数据
                            customRebuildHotCommentsCacheAsync(bizType, bizId);
                            return PageResult.of(pageList, total);
                        }
                    } finally {
                        redisLockUtil.unlock(lockKey, lockVal);
                    }
                } else {
                    try {
                        Thread.sleep(50);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    continue;
                }
            }
        } else {//未物理过期
            DataType type = stringRedisTemplate.type(redisKey);
            // ✓ String类型表示空评论区占位符
            if (DataType.STRING.equals(type)) {//空评论区
                return PageResult.empty();
            } else {
                Long total = stringRedisTemplate.opsForZSet().zCard(redisKey);
                Set<ZSetOperations.TypedTuple<String>> pageTuples = stringRedisTemplate.opsForZSet().reverseRangeByScoreWithScores(
                        redisKey,
                        0,
                        max,
                        offset,
                        pageSize
                );

                if (pageTuples == null || pageTuples.isEmpty()) {
                    return PageResult.empty();
                }

                // 构建结果
                List<Long> commentIds = pageTuples.stream()
                        .map(ZSetOperations.TypedTuple::getValue)
                        .filter(v -> v != null && !"null".equals(v))
                        .map(Long::valueOf)
                        .collect(Collectors.toList());
                List<CommentResponse> pageList = buildCommentResponseList(userId, commentIds, BizContentType.BIZ_VIDEO.equals(bizType));

                //逻辑过期
                String logicExpireTimeStr = stringRedisTemplate.opsForValue().get(shadowKey);
                if (logicExpireTimeStr != null) {
                    Long logicExpireTime = Long.parseLong(logicExpireTimeStr);
                    if (logicExpireTime < System.currentTimeMillis()) {
                        //setnx抢锁
                        String lockKey = BizContentType.BIZ_VIDEO.equals(bizType) ?
                                "Top-hot-comments-logic-expire" + bizId :
                                "Sub-hot-comments-logic-expire" + bizId;

                        String lockVal = Thread.currentThread().getName();

                        boolean isLock = redisLockUtil.tryLock(lockKey, lockVal);
                        if (isLock) {//抢到锁的重建缓存，没抢到的直接返回旧数据
                            //异步重建根评论热榜缓存，锁自动过期，避免抢锁期间频繁提交任务，后续重建后会重置逻辑过期时间
                            try {
                                // 提交异步任务
                                customRebuildHotCommentsCacheAsync(bizType, bizId);
                            } catch (Exception e) {
                                // 仅仅记录日志，不要抛出异常影响主流程返回旧数据
                                log.error("触发异步热榜重建失败, bizId:{},bizType:{}", bizId, bizType.getDesc(), e);
                            }
                        }
                    }
                } else {
                    stringRedisTemplate.opsForValue().set(shadowKey, String.valueOf(RedisKeyUtils.getTtlCommentLogical()));
                }
                stringRedisTemplate.expire(redisKey, RedisKeyUtils.getTtlCommentPhysics(), TimeUnit.SECONDS);
                stringRedisTemplate.expire(shadowKey, RedisKeyUtils.getTtlCommentPhysics(), TimeUnit.SECONDS);
                // 返回缓存数据
                return PageResult.of(pageList, total);
            }
        }

        return PageResult.empty();
    }

    private List<CommentResponse> customRebuildHotCommentsCacheLite(Long userId, Long bizId, BizContentType bizType, Integer pageSize) {
        List<LiteHotCacheInfo> liteHotCacheInfos;
        String redisKey, shadowKey;
        if (BizContentType.BIZ_VIDEO.equals(bizType)) {
            redisKey = RedisKeyUtils.getKeyTopHotComment(bizId);
            shadowKey = RedisKeyUtils.getKeyTopShadowHotComment(bizId);
            liteHotCacheInfos = commentStatsMapper.getTopHotLite(bizId);
        } else if (BizContentType.BIZ_COMMENT.equals(bizType)) {
            redisKey = RedisKeyUtils.getKeySubHotComment(bizId);
            shadowKey = RedisKeyUtils.getKeySubShadowHotComment(bizId);
            liteHotCacheInfos = commentStatsMapper.getSubHotLite(bizId);
        } else {
            return new ArrayList<>();
        }

        if (liteHotCacheInfos == null || liteHotCacheInfos.isEmpty()) {
            stringRedisTemplate.opsForValue().setIfAbsent(redisKey, "");
            stringRedisTemplate.expire(redisKey, RedisKeyUtils.getTtlCommentLite(), TimeUnit.SECONDS);
            return new ArrayList<>();
        }

        // 3. 【关键修改】统一算分算法
        // 将 DB 里的数据映射为 Redis Tuple，同时应用重力算法
        Set<ZSetOperations.TypedTuple<String>> tuples = liteHotCacheInfos.stream()
                .map(info -> {
                    // 🌟 这里必须和异步全量重建使用完全相同的算法和参数 (1.8)
                    // 前提：LiteHotCacheInfo 必须包含 replyCount 和 createTime
                    Double score = CommentScoreUtil.calculateGravityScore(
                            info.getLikeCount(),
                            info.getCommentCount(), // 需确保 SQL 查了回复数
                            info.getCreateTime(),   // 需确保 SQL 查了时间
                            1.8                     // 重力因子常量
                    );

                    return new DefaultTypedTuple<>(
                            String.valueOf(info.getCommentId()),
                            score);
                })
                .collect(Collectors.toSet());

        // 4. 【优化】Pipeline 批量写入 (删除旧 -> 写入新 -> 设置短过期)
        stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
            @Override
            public Object execute(RedisOperations operations) throws DataAccessException {
                // A. 既然是重建，先清理旧数据（避免新旧数据混杂，虽然 Lite 版一般是覆盖，但删了更干净）
                operations.delete(redisKey);

                // B. 写入 ZSet
                operations.opsForZSet().add(redisKey, tuples);

                // C. 设置较短的过期时间 (e.g. 30秒)
                // Lite 版只是为了撑过异步重建的那几秒钟
                operations.expire(redisKey, RedisKeyUtils.getTtlCommentLite(), TimeUnit.SECONDS);
                // shadow key逻辑过期时间和物理过期时间和lite保持一致
                operations.opsForValue().set(shadowKey, String.valueOf(RedisKeyUtils.getTtlCommentLogical()));
                operations.expire(shadowKey, RedisKeyUtils.getTtlCommentLite(), TimeUnit.SECONDS);
                return null;
            }
        });

        // 5. 返回结果
        // 提取 ID 列表
        List<Long> commentIds = liteHotCacheInfos.stream().map(info -> new AbstractMap.SimpleEntry<>(
                        info.getCommentId(),
                        CommentScoreUtil.calculateGravityScore(
                                info.getLikeCount(),
                                info.getCommentCount(), // 需确保 SQL 查了回复数
                                info.getCreateTime(),   // 需确保 SQL 查了时间
                                1.8                     // 重力因子常量
                        )))      // 2. 过滤Score为null的异常数据（避免排序报错）
                .filter(entry -> entry.getValue() != null)
                // 3. 按Score降序排序（核心：热门Score高的排前面）
                .sorted(Map.Entry.comparingByValue(Comparator.reverseOrder()))
                // 4. 只保留前20个元素
                .limit(pageSize)
                // 5. 提取键（评论ID），转换为Long类型
                .map(Map.Entry::getKey)
                // 6. 收集为List<Long>
                .collect(Collectors.toList());

        // 注意：liteHotCacheInfos 原本是按点赞排序的。
        // 经过 calculateGravityScore 后，tuples 里的分数变了。
        // Redis ZSet 会自动按新分数排序。
        // 如果你希望返回给前端的顺序和 Redis 里存的一致，
        // 建议在这里对 commentIds 也根据刚刚算出来的 score 进行一次重排序（可选，为了极致体验）。
        // 简单起见，直接返回原顺序通常也行，因为 Lite 版通常只有 Top 50，顺序微调影响不大。

        return buildCommentResponseList(userId, commentIds, BizContentType.BIZ_VIDEO.equals(bizType));
    }

    // 发mq异步重建top hot comment
    private void customRebuildHotCommentsCacheAsync(BizContentType bizType, Long bizId) {
        String msgKey = bizType.getDesc() + ":" + bizId;
        CommentMessage message = new CommentMessage();
        if (BizContentType.BIZ_VIDEO.equals(bizType)) {// 重建video_id下的根评论热榜
            message.setVideoId(bizId);
        } else if (BizContentType.BIZ_COMMENT.equals(bizType)) {// 重建top_id下的子评论热榜
            message.setTopId(bizId);
        } else {
            log.warn("评论区根评论/子评论热榜数据异步重建，业务类型(video/comment)不符：{}", bizType.getDesc());
            return;
        }

        try {
            mqSender.sendSync(
                    InteractConstant.ROCKETMQ_TOPIC_COMMENT_HOT_REBUILD,
                    InteractConstant.ROCKETMQ_TAG_COMMENT_HOT,
                    msgKey,
                    message);
        } catch (Exception e) {
            log.warn("评论区根评论/子评论热榜数据异步重建失败，业务类型:{},业务id：{}", bizType.getDesc(), bizId);
        }
    }

    //CompletableFuture并行获取结果
    private List<CommentResponse> buildCommentResponseList(Long userId, List<Long> commentIds, boolean isTop) {
        if (commentIds == null || commentIds.isEmpty()) {
            return new ArrayList<>();
        }

        // 过滤已删除评论，只查询正常状态的评论
        LambdaQueryWrapper<Comment> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(Comment::getId, commentIds)
                .eq(Comment::getStatus, CommentStatus.NORMAL);
        List<Comment> comments = commentMapper.selectList(wrapper);

        // 如果所有评论都已删除，返回空列表
        if (comments == null || comments.isEmpty()) {
            return new ArrayList<>();
        }

        // 获取正常状态的评论ID列表
        List<Long> validCommentIds = comments.stream()
                .map(Comment::getId)
                .collect(Collectors.toList());

        List<CommentResponse> commentResponseList = new ArrayList<>();
        for (int i = 0; i < validCommentIds.size(); i++) {
            commentResponseList.add(new CommentResponse());
        }

        CompletableFuture<Void> f1 = CompletableFuture.runAsync(() -> {
            // 查询内容、创建时间
            List<CommentContent> contents = commentContentMapper.selectBatchIds(validCommentIds);
            // 查询评论信息以及 评论数、点赞数(计数组件 redis全量缓存)，当前登录用户是否点赞，是否是当前登录用户
            Map<Long, CommentInfo> commentDetails = buildCommentDetails(userId, BizContentType.BIZ_COMMENT, validCommentIds);
            comments.forEach(comment -> {
                CommentInfo commentInfo = commentDetails.get(comment.getId());
                commentInfo.setAuthor(comment.getUserId().equals(userId));
            });

            for (int i = 0; i < validCommentIds.size(); i++) {
                CommentResponse commentResponse = commentResponseList.get(i);
                commentResponse.setId(validCommentIds.get(i));
                commentResponse.setContent(contents.get(i).getContent());
                commentResponse.setCreateTime(DateTimeUtils.toEpochMilli(comments.get(i).getCreateTime()));
                commentResponse.setCommentInfo(commentDetails.get(validCommentIds.get(i)));
                commentResponseList.set(i, commentResponse);
            }
        }, buildCommentResponsePoolExecutor);

        CompletableFuture<Void> f2 = CompletableFuture.runAsync(() -> {
            if (userId != null) {
                List<Long> publishUserIds = comments.stream()
                        .map(Comment::getUserId)
                        .collect(Collectors.toList());
                List<Long> replyUserIds = comments.stream()
                        .map(Comment::getReplyToUserId)
                        .collect(Collectors.toList());
                // 查询评论者个人信息（头像、昵称）（用户信息 user缓存）
                Map<Long, UserInfoDetail> publishUserInfos = buildUserDetails(publishUserIds);
                // 查询被评论者个人信息（头像，昵称）（用户信息 user缓存）
                Map<Long, UserInfoDetail> replyUserInfos = buildUserDetails(replyUserIds);
                // 组装结果
                for (int i = 0; i < validCommentIds.size(); i++) {
                    CommentResponse commentResponse = commentResponseList.get(i);
                    Comment comment = comments.get(i);
                    commentResponse.setUserInfo(publishUserInfos.get(comment.getUserId()));
                    commentResponse.setReplyToUserInfo(replyUserInfos.get(comment.getReplyToUserId()));
                    commentResponseList.set(i, commentResponse);
                }
            }
        }, buildCommentResponsePoolExecutor);

        // 楼中楼预览(根评论特有，>=10条的只展示前2条，<10条的不展示)
        CompletableFuture<Void> f3 = CompletableFuture.runAsync(() -> {
            if (isTop) {
                Map<Long, TopReplyInfo> topCommentsReply = buildTopCommentsReply(validCommentIds);
                for (int i = 0; i < validCommentIds.size(); i++) {
                    CommentResponse commentResponse = commentResponseList.get(i);

                    Long replyCounts = topCommentsReply.get(validCommentIds.get(i)).getReplyCount();
                    commentResponse.setReplyCommentCount(replyCounts);
                    if (replyCounts < 10) {
                        commentResponse.setTopReplies(new ArrayList<>());
                    } else {
                        commentResponse.setTopReplies(topCommentsReply.get(validCommentIds.get(i)).getReplyComments());
                    }
                    commentResponseList.set(i, commentResponse);
                }
            }
        }, buildCommentResponsePoolExecutor);

        // 等待完成
        CompletableFuture.allOf(f1, f2, f3).join();

        return commentResponseList;
    }

    private Map<Long, TopReplyInfo> buildTopCommentsReply(List<Long> commentIds) {
        Map<Long, TopReplyInfo> resultMap = new HashMap<>();

        // 0. 先批量检查 key 类型，过滤掉 String 占位符（空评论区）
        Set<Long> stringKeyIds = new HashSet<>();
        List<Object> typeResults = stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
            @Override
            public Object execute(RedisOperations operations) throws DataAccessException {
                for (Long commentId : commentIds) {
                    String key = RedisKeyUtils.getKeySubHotComment(commentId);
                    operations.type(key);
                }
                return null;
            }
        });
        for (int i = 0; i < commentIds.size(); i++) {
            if (DataType.STRING.equals(typeResults.get(i))) {
                stringKeyIds.add(commentIds.get(i));
            }
        }

        // 过滤出可安全执行 ZSet 操作的 commentId
        List<Long> zsetCommentIds = commentIds.stream()
                .filter(id -> !stringKeyIds.contains(id))
                .collect(Collectors.toList());

        // 1. 批量发送命令查询 zset (使用 SessionCallback)
        List<Object> pipelinedResults = zsetCommentIds.isEmpty() ? Collections.emptyList() :
                stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
            @Override
            public Object execute(RedisOperations operations) throws DataAccessException {
                for (Long commentId : zsetCommentIds) {
                    String key = RedisKeyUtils.getKeySubHotComment(commentId);
                    // 命令1: 查询总数 (返回 Long)
                    operations.opsForZSet().zCard(key);
                    // 命令2: 查询前2条 (返回 Set<String>)
                    operations.opsForZSet().reverseRange(key, 0, 1);
                }
                return null;
            }
        });

        // 对 String 占位符的 commentId，直接设置空默认值
        for (Long id : stringKeyIds) {
            TopReplyInfo topReplyInfo = new TopReplyInfo();
            topReplyInfo.setReplyCount(0L);
            topReplyInfo.setReplyComments(Collections.emptyList());
            resultMap.put(id, topReplyInfo);
        }

        // 2. 解析查询结果
        int baseIndex = 0;
        List<Long> missingIds = new ArrayList<>();

        for (Long commentId : zsetCommentIds) {
            TopReplyInfo topReplyInfo = new TopReplyInfo();

            // 结果1: zCard 返回的是 Long，不需要 parseLong
            Object countObj = pipelinedResults.get(baseIndex);
            // 结果2: reverseRange 返回的是 Set<String>，不需要 new String(bytes)
            Object rangeObj = pipelinedResults.get(baseIndex + 1);

            // 注意: zCard 如果 key 不存在通常返回 0，pipeline 中偶尔可能为 null
            Long replyCount = (countObj instanceof Long) ? (Long) countObj : 0L;

            // 如果数量为0 (表示缓存缺失或真的没回复)，或者结果异常，加入重建列表
            // 这里的逻辑根据你的业务微调：如果是热榜，通常 key 不存在(0) 就意味着需要重建
            if (replyCount == 0 || rangeObj == null) {
                missingIds.add(commentId);
                // 这里为了防止空指针，先给个默认值，等下面 rebuild 覆盖
                topReplyInfo.setReplyCount(0L);
                topReplyInfo.setReplyComments(Collections.emptyList());
            } else {
                topReplyInfo.setReplyCount(replyCount);

                // 强转为 Set<String>
                Set<String> replyIdsStr = (Set<String>) rangeObj;
                List<Long> replyCommentIds = replyIdsStr.stream()
                        .map(Long::parseLong)
                        .collect(Collectors.toList());

                topReplyInfo.setReplyComments(
                        buildCommentResponseList(null, replyCommentIds, false));
            }

            resultMap.put(commentId, topReplyInfo);
            baseIndex += 2;
        }

        // 3. 遍历未命中评论id, 重建缓存 (逻辑保持不变)
        for (Long missingId : missingIds) {
            // 重建缓存并获取结果,只获取前2条
            List<CommentResponse> commentResponses = customRebuildHotCommentsCacheLite(null, missingId, BizContentType.BIZ_COMMENT, 2);

            // 更新 resultMap
            TopReplyInfo topReplyInfo = resultMap.get(missingId);
            // 这里需要注意：rebuild 后可能实际上数据库里也是空的
            if (commentResponses != null && !commentResponses.isEmpty()) {
                topReplyInfo.setReplyComments(commentResponses);
                // 如果重建后的数据没有总数信息，可能需要从 list size 推断或者再次查询，视你 rebuild 方法的返回而定
                // 假设 rebuild 只是填充列表，这里简单修正 count (可选)
                topReplyInfo.setReplyCount((long) commentResponses.size()); // 仅作示例
            }
            resultMap.put(missingId, topReplyInfo);
        }

        return resultMap;
    }

    // 返回用户头像信息、昵称信息，获取失败直接返回默认值，后开启异步缓存重建
    private Map<Long, UserInfoDetail> buildUserDetails(List<Long> userIds) {
        return cacheFacade.getUserInfoBatch(userIds);
    }

    private Map<Long, CommentInfo> buildCommentDetails(Long userId, BizContentType bizType, List<Long> bizIds) {
        Map<Long, CommentInfo> resultMap = new HashMap<>(bizIds.size());

        // 统计数据（点赞数、回复数）
        Map<Long, StatsInfo> statsMap = cacheFacade.getStatsBatch(bizType, bizIds);
        // 点赞状态
        Map<Long, Boolean> likeStatusMap = userId != null
                ? cacheFacade.getInteractStatusBatch(userId, bizType, InteractOperationType.OPERATION_LIKE, bizIds)
                : Collections.emptyMap();

        for (Long bizId : bizIds) {
            CommentInfo info = new CommentInfo();
            StatsInfo stats = statsMap.get(bizId);
            info.setLikeCount(stats != null ? stats.getLikeCount() : 0L);
            info.setReplyCount(stats != null ? stats.getCommentCount() : 0L);
            info.setLiked(likeStatusMap.getOrDefault(bizId, false));
            resultMap.put(bizId, info);
        }
        return resultMap;
    }

    private PageResult<CommentResponse> customHandleQueryLatestComments(Long userId, BizContentType bizType, Long bizId, Long cursor, Integer pageSize) {
        // 根据（上一次最后一条数据）的游标cursor（时间戳），首页cursor==0 or null查询pageSize条数据返回
        String redisKey;
        if (BizContentType.BIZ_VIDEO.equals(bizType)) {//根评论
            redisKey = RedisKeyUtils.getKeyTopLatestComment(bizId);
        } else {//子评论区
            redisKey = RedisKeyUtils.getKeySubLatestComment(bizId);
        }

        int offset = (cursor == null || cursor == 0) ? 0 : 1;
        double max = (cursor == null || cursor == 0) ? Double.MAX_VALUE : cursor.doubleValue();

        if (!stringRedisTemplate.hasKey(redisKey)) {//是否物理过期
            //setnx抢锁
            String lockKey;
            if (BizContentType.BIZ_VIDEO.equals(bizType)) {//根评论
                lockKey = "Top-latest-comments" + bizId;
            } else {//子评论区
                lockKey = "Sub-latest-comments" + bizId;
            }

            String lockVal = Thread.currentThread().getName();
            long deadline = System.currentTimeMillis() + 2000;
            while (System.currentTimeMillis() < deadline) {
                boolean isLock = redisLockUtil.tryLock(lockKey, lockVal);
                if (isLock) {
                    try {
                        // 双重校验
                        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(redisKey))) {
                            DataType dcType = stringRedisTemplate.type(redisKey);
                            if (DataType.STRING.equals(dcType)) {
                                return PageResult.empty();
                            }
                            Long total = stringRedisTemplate.opsForZSet().zCard(redisKey);
                            Set<ZSetOperations.TypedTuple<String>> pageTuples = stringRedisTemplate.opsForZSet().reverseRangeByScoreWithScores(
                                    redisKey,
                                    0,
                                    max,
                                    offset,
                                    pageSize
                            );

                            List<Long> commentIds = pageTuples.stream()
                                    .map(ZSetOperations.TypedTuple::getValue)
                                    .filter(v -> v != null && !"null".equals(v))
                                    .map(Long::valueOf)
                                    .collect(Collectors.toList());
                            List<CommentResponse> pageList = buildCommentResponseList(userId, commentIds, BizContentType.BIZ_VIDEO.equals(bizType));
                            return PageResult.of(pageList, total);
                        } else {
                            //查询db快速返回最新数据
                            List<CommentResponse> pageList = customRebuildLatestCommentsCache(userId, bizType, bizId);
                            // ✓ 检查key类型，避免String类型的占位符干扰
                            DataType type = stringRedisTemplate.type(redisKey);
                            Long total = DataType.STRING.equals(type) ? 0L : stringRedisTemplate.opsForZSet().zCard(redisKey);
                            return PageResult.of(pageList, total);
                        }
                    } finally {
                        redisLockUtil.unlock(lockKey, lockVal);
                    }
                } else {
                    try {
                        Thread.sleep(50);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    continue;
                }
            }
        } else {//未物理过期
            DataType type = stringRedisTemplate.type(redisKey);
            if (DataType.STRING.equals(type)) {//空评论区
                return PageResult.empty();
            } else {
                Long total = stringRedisTemplate.opsForZSet().zCard(redisKey);
                Set<ZSetOperations.TypedTuple<String>> pageTuples = stringRedisTemplate.opsForZSet().reverseRangeByScoreWithScores(
                        redisKey,
                        0,
                        max,
                        offset,
                        pageSize
                );

                if (pageTuples == null || pageTuples.isEmpty()) {
                    return PageResult.empty();
                }

                // 构建结果
                List<Long> commentIds = pageTuples.stream()
                        .map(ZSetOperations.TypedTuple::getValue)
                        .filter(v -> v != null && !"null".equals(v))
                        .map(Long::valueOf)
                        .collect(Collectors.toList());
                List<CommentResponse> pageList = buildCommentResponseList(userId, commentIds, BizContentType.BIZ_VIDEO.equals(bizType));
                // 返回缓存数据
                return PageResult.of(pageList, total);
            }
        }
        return PageResult.empty();
    }

    private List<CommentResponse> customRebuildLatestCommentsCache(Long userId, BizContentType bizType, Long bizId) {
        // 查询DB最新200条子评论
        LambdaQueryWrapper<Comment> wrapper = new LambdaQueryWrapper<>();
        if (BizContentType.BIZ_VIDEO.equals(bizType)) {
            wrapper.eq(Comment::getVideoId, bizId)
                    .eq(Comment::getTopId, 0)
                    .eq(Comment::getStatus, CommentStatus.NORMAL)
                    .orderByDesc(Comment::getCreateTime)
                    .last("limit 200");
        } else {
            wrapper.eq(Comment::getTopId, bizId)
                    .ne(Comment::getParentId, 0)
                    .eq(Comment::getStatus, CommentStatus.NORMAL)
                    .orderByDesc(Comment::getCreateTime)
                    .last("limit 200");

        }
        List<Comment> comments = commentMapper.selectList(wrapper);

        if (comments == null || comments.isEmpty()) {
            return new ArrayList<>();
        }

        // 构建Redis ZSet数据
        String keyLatestComment;
        if (BizContentType.BIZ_VIDEO.equals(bizType)) {
            keyLatestComment = RedisKeyUtils.getKeyTopLatestComment(bizId);
        } else {
            keyLatestComment = RedisKeyUtils.getKeySubLatestComment(bizId);
        }

        Set<ZSetOperations.TypedTuple<String>> tuples = new HashSet<>();
        List<Long> commentIds = new ArrayList<>();
        for (Comment comment : comments) {
            commentIds.add(comment.getId());
            Double score = DateTimeUtils.toEpochMilli(comment.getCreateTime()).doubleValue();
            tuples.add(new DefaultTypedTuple<>(String.valueOf(comment.getId()), score));
        }

        // 写入Redis
        stringRedisTemplate.opsForZSet().add(keyLatestComment, tuples);
        stringRedisTemplate.expire(keyLatestComment, RedisKeyUtils.getTtlCommentPhysics(), TimeUnit.SECONDS);

        // 构建响应
        return buildCommentResponseList(userId, commentIds, false);
    }
}

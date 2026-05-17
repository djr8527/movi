package ljl.bilibili.movivideointeract.consumer;

import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.movivideointeract.constant.InteractConstant;
import ljl.bilibili.movivideointeract.entity.comment.Comment;
import ljl.bilibili.movivideointeract.entity.comment.CommentContent;
import ljl.bilibili.movivideointeract.entity.stats.CommentStats;
import ljl.bilibili.movivideointeract.mapper.comment.CommentContentMapper;
import ljl.bilibili.movivideointeract.mapper.comment.CommentMapper;
import ljl.bilibili.movivideointeract.mapper.stats.CommentStatsMapper;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.CommentStatus;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import ljl.bilibili.movivideointeract.model.message.CommentMessage;
import ljl.bilibili.movivideointeract.util.RedisKeyUtils;
import ljl.bilibili.movivideointeract.util.StatLocalBuffer;
import ljl.bilibili.util.DateTimeUtils;
import ljl.bilibili.util.LuaUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.spring.annotation.ConsumeMode;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.connection.DataType;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

@Slf4j
@Component
@RocketMQMessageListener(
        topic = InteractConstant.ROCKETMQ_TOPIC_COMMENT,
        consumerGroup = InteractConstant.ROCKETMQ_CONSUMER_GROUP_COMMENT_RECORD,
        consumeMode = ConsumeMode.CONCURRENTLY,
        selectorExpression = InteractConstant.ROCKETMQ_TAG_COMMENT + " || " + InteractConstant.ROCKETMQ_TAG_UNCOMMENT)
public class CommentRecordConsumer extends MqConsumerTemplate<CommentMessage> {
    @Resource
    private CommentMapper commentMapper;
    @Resource
    private CommentContentMapper commentContentMapper;
    @Resource
    private CommentStatsMapper commentStatsMapper;
    @Resource
    private StatLocalBuffer statLocalBuffer;
    @Resource
    private TransactionTemplate transactionTemplate;
    @Resource
    private LuaUtil luaUtil;
    @Resource(name = "writeCommentRanklistScript")
    private DefaultRedisScript<List> writeCommentRanklistScript;
    @Resource
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 评论记录插入/删除，评论计数，评论缓存维护
     *
     * @param message 评论消息体
     * @param ext     消息队列元数据
     */
    @Override
    protected void execute(CommentMessage message, MessageExt ext) {
        String tag = ext.getTags();
        if (tag.equals(InteractConstant.ROCKETMQ_TAG_COMMENT)) {//评论
            handleComment(message);
        } else if (tag.equals(InteractConstant.ROCKETMQ_TAG_UNCOMMENT)) {//删除评论
            handleUnComment(message);
        }
    }

    /**
     * 发布评论
     *
     * @param message 评论消息体
     */
    private void handleComment(CommentMessage message) {
        Comment comment = CommentMessage.toCommentEntity(message);
        comment.setId(message.getCommentId());
        // todo 风控机制
        comment.setStatus(CommentStatus.NORMAL);

        CommentContent commentContent = new CommentContent();
        commentContent.setId(message.getCommentId());
        commentContent.setContent(message.getContent());

        CommentStats commentStats = CommentStats.init(
                message.getCommentId(), message.getReplyToUserId(), message.getVideoId(), message.getTopId());
        boolean isNewInsert;
        // 1.插入db
        //db插入失败抛出异常让消费者重新消费
        isNewInsert = Boolean.TRUE.equals(
                transactionTemplate.execute(status -> {
                    try {
                        // 1.插入db
                        commentMapper.insert(comment);
                        commentContentMapper.insert(commentContent);
                        commentStatsMapper.insert(commentStats);
                        return true;
                    } catch (DuplicateKeyException e) {
                        log.warn("评论已存在，跳过数据库写入，继续执行 Redis 操作。id: {}", comment.getId());
                        return false;
                    } catch (Exception e) {
                        status.setRollbackOnly();
                        throw new RuntimeException(e);//db插入失败抛出异常让消费者重新消费
                    }
                }));

        // 2.redis排行榜缓存更新
        try {
            writeToRedisCache(message.getVideoId(), message.getTopId(), message.getParentId(), message.getCommentId());
        } catch (Exception e) {
            log.warn("redis评论排行榜缓存写入失败，抛出异常消费重试，id: {}", comment.getId());
            throw new RuntimeException(e);
        }

        // 3.视频总评论计数
        if (isNewInsert) {
            statLocalBuffer.increment(BizContentType.BIZ_VIDEO, InteractOperationType.OPERATION_COMMENT, message.getVideoId(), 1);
            if (message.getParentId() != 0) {//子评论计数（根评论的回复数+1）
                statLocalBuffer.increment(BizContentType.BIZ_COMMENT, InteractOperationType.OPERATION_COMMENT, message.getTopId(), 1);
            }
        }
    }

    /**
     * 删除评论（逻辑删除+异步定时归档）
     *
     * @param message 评论消息体
     */
    private void handleUnComment(CommentMessage message) {
        Long videoId = message.getVideoId();
        Long topId = message.getTopId();
        Long parentId = message.getParentId();
        Long commentId = message.getCommentId();

        int rows;
        if (parentId == 0) {// 1.删除根评论 删除id == comment_id的评论+删除所有top_id == comment_id 的评论
            rows = commentMapper.deleteTopCommentReplyLogic(commentId, CommentStatus.LOGIC_DELETE);
        } else {// 1.2删除楼中楼 删除id == comment_id的评论
            rows = commentMapper.deleteSubCommentReplyLogic(commentId, CommentStatus.LOGIC_DELETE);
        }

        if (rows > 0) {
            // 2.redis排行榜缓存更新（直接删除member，读时重建）
            deleteRedisCache(videoId, topId, parentId, commentId);

            // 3.视频总评论计数
            int cnt = -rows;
            statLocalBuffer.increment(BizContentType.BIZ_VIDEO, InteractOperationType.OPERATION_COMMENT, videoId, cnt);
            if (parentId != 0) {
                statLocalBuffer.increment(BizContentType.BIZ_COMMENT, InteractOperationType.OPERATION_COMMENT, topId, cnt);
            }
        }
    }

    // =============== 辅助方法 ===========================
    private void writeToRedisCache(Long videoId, Long topId, Long parentId, Long commentId) {
        String latestKey;
        String hotKey;
        if (parentId == 0) {// 根评论
            latestKey = RedisKeyUtils.getKeyTopLatestComment(videoId);
            hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        } else {// 评论回复
            latestKey = RedisKeyUtils.getKeySubLatestComment(topId);
            hotKey = RedisKeyUtils.getKeySubHotComment(topId);
        }
        String member = commentId.toString();
        Double latestScore = DateTimeUtils.toEpochMilli(LocalDateTime.now()).doubleValue();
        Long physicExpireTime = RedisKeyUtils.getTtlCommentPhysics();

        // lua 更新时间榜
        luaUtil.executeScript(writeCommentRanklistScript,
                Collections.singletonList(latestKey),
                member, latestScore, physicExpireTime);

        // 清理热榜空评论区占位符，触发下次查询时读时重建
        if (DataType.STRING.equals(stringRedisTemplate.type(hotKey))) {
            stringRedisTemplate.delete(hotKey);
        }
    }

    private void deleteRedisCache(Long videoId, Long topId, Long parentId, Long commentId) {
        if (parentId == 0) {// 删除根评论
            String topLatestKey = RedisKeyUtils.getKeyTopLatestComment(videoId);
            String subLatestKey = RedisKeyUtils.getKeySubLatestComment(commentId);

            String member = String.valueOf(commentId);
            stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
                @Override
                public Object execute(RedisOperations operations) throws DataAccessException {
                    operations.opsForZSet().remove(topLatestKey, member);
                    operations.delete(subLatestKey);
                    return null;
                }
            });
        } else {// 删除评论回复
            String subLatestKey = RedisKeyUtils.getKeySubLatestComment(topId);
            String member = String.valueOf(commentId);
            stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
                @Override
                public Object execute(RedisOperations operations) throws DataAccessException {
                    operations.opsForZSet().remove(subLatestKey, member);
                    return null;
                }
            });
        }
    }

    // 空实现
    @Override
    protected void execute(CommentMessage message) {
    }
}

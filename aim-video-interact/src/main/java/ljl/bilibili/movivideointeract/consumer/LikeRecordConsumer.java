package ljl.bilibili.movivideointeract.consumer;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.movivideointeract.constant.InteractConstant;
import ljl.bilibili.movivideointeract.entity.like.Like;
import ljl.bilibili.movivideointeract.mapper.like.LikeMapper;
import ljl.bilibili.movivideointeract.model.message.LikeMessage;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import ljl.bilibili.movivideointeract.util.RedisKeyUtils;
import ljl.bilibili.util.LuaUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.spring.annotation.ConsumeMode;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RocketMQMessageListener(
        topic = InteractConstant.ROCKETMQ_TOPIC_LIKE,
        consumerGroup = InteractConstant.ROCKETMQ_CONSUMER_GROUP_LIKE_RECORD,
        consumeMode = ConsumeMode.ORDERLY,
        selectorExpression = InteractConstant.ROCKETMQ_TAG_LIKE + " || " + InteractConstant.ROCKETMQ_TAG_UNLIKE)
public class LikeRecordConsumer extends MqConsumerTemplate<LikeMessage> {
    @Resource
    private LikeMapper likeMapper;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource(name = "rollbackForCountScript")
    private DefaultRedisScript<Long> rollbackForCountScript;
    @Resource
    private LuaUtil luaUtil;

    /**
     * 业务方法入口
     * 订阅点赞消息和取消点赞消息，负责点赞消息的入库
     *
     * @param message 点赞消息记录
     * @param ext     消息额外参数
     */
    @Override
    protected void execute(LikeMessage message, MessageExt ext) {
        String tag = ext.getTags();
        BizContentType bizType = message.getTargetType();
        Long bizId = message.getTargetId();
        if (InteractConstant.ROCKETMQ_TAG_LIKE.equals(tag)) {//点赞
            Like like = new Like();
            BeanUtil.copyProperties(message, like);
            try {
                int rows = likeMapper.insert(like);
                if(rows>0){
                    log.info("点赞记录插入,key-{}", ext.getKeys());
                }
            } catch (DuplicateKeyException e) {
                // redis扣减计数
                rollbackCount(bizType, bizId, -1);

                Like updateLike = new Like();
                updateLike.setCreateTime(LocalDateTime.now()); // 刷新为当前时间

                likeMapper.update(updateLike, new LambdaUpdateWrapper<Like>()
                        .eq(Like::getUserId, message.getUserId())
                        .eq(Like::getTargetId, bizId)
                        .eq(Like::getTargetType, bizType));

                // 3. 修复 Redis 状态 (防御性)
                String statusKey = RedisKeyUtils.getKeyStatus(InteractOperationType.OPERATION_LIKE, message.getUserId());
                String statusField = RedisKeyUtils.getFieldStatus(bizType, bizId);
                stringRedisTemplate.opsForHash().put(statusKey, statusField, "1");

                log.info("老数据点赞复活，时间已刷新: uid={}, vid={}", message.getUserId(), bizId);
                log.info("重复点赞，已忽略,key-{}", ext.getKeys());
            }
        } else if (InteractConstant.ROCKETMQ_TAG_UNLIKE.equals(tag)) {//取消点赞
            int rows = likeMapper.delete(new LambdaQueryWrapper<Like>()
                    .eq(Like::getUserId, message.getUserId())
                    .eq(Like::getTargetId, message.getTargetId())
                    .eq(Like::getTargetType, message.getTargetType()));
            if(rows==0){
                rollbackCount(bizType, bizId, 1);
                log.warn("无效取消点赞(数据不存在)，已回滚计数: vid={}",  bizId);
            }
            if(rows>0){
                log.info("点赞记录删除,key-{}", ext.getKeys());
            }
        }
    }

    // 自定义redis查重重试时间
    @Override
    protected long getDedupExpireTime() {
        return 30;
    }

    @Override
    protected TimeUnit getDedupExpireTimeUnit() {
        return TimeUnit.SECONDS;
    }

    // 空实现
    @Override
    protected void execute(LikeMessage message) {
    }

    private void rollbackCount(BizContentType bizType, Long bizId, long delta) {
        String viewKey = RedisKeyUtils.getKeyStatsView(bizType, bizId);
        String incKey = RedisKeyUtils.getKeyStatsInc(bizType, bizId);
        String field = RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_LIKE);
        Long ttl = RedisKeyUtils.getExpireTimeStatsViewPhysics();

        luaUtil.executeScript(rollbackForCountScript,
                Arrays.asList(viewKey,incKey),
                field,
                delta,
                ttl);
    }
}

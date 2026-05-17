package ljl.bilibili.notice.consumer;

import cn.hutool.core.bean.BeanUtil;
import ljl.bilibili.movicommonmq.constant.NoticeMqConstant;
import ljl.bilibili.movicommonmq.model.dto.NoticeMessage;
import ljl.bilibili.movicommonmq.model.enums.NoticeTypeEnum;
import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.notice.entity.Notice;
import ljl.bilibili.notice.mapper.NoticeMapper;
import ljl.bilibili.notice.model.enums.NoticeReadStatusEnum;
import ljl.bilibili.notice.utils.RedisKeyUtils;
import ljl.bilibili.util.DateTimeUtils;
import ljl.bilibili.util.LuaUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RocketMQMessageListener(
        topic = NoticeMqConstant.ROCKETMQ_TOPIC_NOTICE_CENTER,
        consumerGroup = NoticeMqConstant.ROCKETMQ_CONSUMER_GROUP_NOTICE_CENTER
)
public class NoticeConsumer extends MqConsumerTemplate<NoticeMessage> {

    @Resource
    private NoticeMapper noticeMapper;
    @Resource
    private LuaUtil luaUtil;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource(name = "noticeAggScript")
    private DefaultRedisScript<Long> noticeAggScript;

    private static final Integer AGG_LIMIT = 3;

    @Override
    protected void execute(NoticeMessage message) {
        NoticeTypeEnum noticeType = NoticeTypeEnum.getByCode(message.getType());
        if (noticeType == null) {
            log.error("[NoticeConsumer] 未知通知类型, message={}", message);
            return;
        }

        // 1. 根据行为性质分流处理
        switch (noticeType) {
            case LIKE:
            case COLLECT:
                // 聚合类型：只写 Redis 聚合窗口，未读计数在定时任务落库时统一更新
                handleAggregateNotice(message);
                break;
            case COMMENT:
            case SYSTEM:
                boolean inserted = handleSingleNotice(message);
                // 独立类型：入库成功才更新未读计数（幂等跳过时不加）
                if (inserted) {
                    incrementUnreadCount(message.getReceiverId(), noticeType);
                }
                break;
            default:
                log.warn("[NoticeConsumer] 未匹配的处理逻辑, type={}", noticeType);
        }
    }

    /**
     * 处理点赞、收藏（聚合模式：Lua脚本操作Redis）
     */
    private void handleAggregateNotice(NoticeMessage message) {
        String aggKey = RedisKeyUtils.get_key_agg(message.getReceiverId(), message.getType(), message.getTargetId());
        try {
            luaUtil.executeScript(noticeAggScript,
                    Collections.singletonList(aggKey),
                    message.getSenderId().toString(),
                    AGG_LIMIT,
                    message.getTimestamp(),
                    message.getTargetType());

            log.info("[NoticeConsumer] 聚合消息处理完成: key={}, senderId={}", aggKey, message.getSenderId());
        } catch (Exception e) {
            log.error("[NoticeConsumer] Redis聚合失败, key={}, message={}", aggKey, message, e);
            // 抛出异常触发现场重试，保证聚合数据最终一致性
            throw new RuntimeException("Redis聚合失败", e);
        }
    }

    /**
     * 处理回复、系统通知（独立模式：直接持久化到MySQL）
     * @return true 入库成功，false 幂等跳过
     */
    private boolean handleSingleNotice(NoticeMessage message) {
        Notice notice = new Notice();
        BeanUtil.copyProperties(message, notice);

        // 字段映射校准
        notice.setSenderIds(String.valueOf(message.getSenderId()));
        notice.setSenderCount(1);
        notice.setStatus(NoticeReadStatusEnum.UNREAD.getCode());
        notice.setCreateTime(DateTimeUtils.fromEpochMilli(message.getTimestamp()));

        try {
            int rows = noticeMapper.insert(notice);
            if (rows > 0) {
                log.info("[NoticeConsumer] 独立消息落库成功: type={}, receiverId={}, noticeId={}",
                        message.getType(), message.getReceiverId(), notice.getId());
                return true;
            }
            return false;
        } catch (DuplicateKeyException e) {
            // 幂等：重复消息直接跳过
            log.info("[NoticeConsumer] 重复消息已忽略: type={}, senderId={}, receiverId={}, targetId={}",
                    message.getType(), message.getSenderId(), message.getReceiverId(), message.getTargetId());
            return false;
        } catch (Exception e) {
            log.error("[NoticeConsumer] 数据库入库失败, receiverId={}, message={}",
                    message.getReceiverId(), message, e);
            throw new RuntimeException("DB入库失败", e);
        }
    }

    /**
     * 更新 Redis 分类未读计数
     * 结构: Hash | Key: notice:unread:count:{userId} | Field: {type} | Value: count
     */
    private void incrementUnreadCount(Long receiverId, NoticeTypeEnum type) {
        String key = RedisKeyUtils.get_key_unread_count(receiverId);
        String field = RedisKeyUtils.get_filed_unread_count(type);
        try {
            stringRedisTemplate.opsForHash().increment(key, field, 1);
            // 设置 30 天过期，防止僵尸号浪费内存
            stringRedisTemplate.expire(key, 30, TimeUnit.DAYS);
        } catch (Exception e) {
            // 未读计数属于辅助功能，若失败仅记录日志，不阻塞主流程重试
            log.error("[NoticeConsumer] 更新未读数失败: userId={}, type={}", receiverId, type, e);
        }
    }
}

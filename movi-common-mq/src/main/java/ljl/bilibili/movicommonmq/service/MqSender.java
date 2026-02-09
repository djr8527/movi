package ljl.bilibili.movicommonmq.service;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import ljl.bilibili.movicommonmq.model.dto.RetryMsgWrapper;
import ljl.bilibili.movicommonmq.util.RetryStrategy;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.producer.SendCallback;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.apache.rocketmq.spring.support.RocketMQHeaders;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * RocketMQ消息发送二次封装
 */
@Component
@Slf4j
public class MqSender {
    @Resource
    private RocketMQTemplate rocketMQTemplate;
    @Resource
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 【场景1：最高可靠性】正常发送
     * @param redisKey 用于区分业务重试队列的Key，建议使用常量
     */
    public <T> void sendReliable(String topic, String tag, String key, String redisKey, T message) {
        if (StrUtil.isBlank(key)) {
            key = IdUtil.fastSimpleUUID();
        }
        // 强校验 redisKey，防止开发人员漏传导致兜底失效
        if (StrUtil.isBlank(redisKey)) {
            log.warn("开发警告：调用 sendReliable 未传入 redisKey，已自动生成默认Key。Topic={}, Tag={}", topic, tag);
            redisKey = "DEFAULT_RETRY_" + topic + "_" + tag;
        }

        String destination = buildDestination(topic, tag);
        Message<T> payload = buildPayload(key, message);

        try {
            // log.debug("mq发送: topic={}, key={}", topic, key);
            SendResult sendResult = rocketMQTemplate.syncSend(destination, payload);

            if (SendStatus.SEND_OK.equals(sendResult.getSendStatus())) {
                log.info("MQ发送成功: key={}, msgId={}", key, sendResult.getMsgId());
            } else {
                log.error("MQ发送状态异常: key={}, status={}", key, sendResult.getSendStatus());
                // 构造 Wrapper 并存入
                RetryMsgWrapper wrapper = new RetryMsgWrapper(topic, tag, key, redisKey, JSONUtil.toJsonStr(message),"SendStatus: " + sendResult.getSendStatus());
                saveToRedis(wrapper);
            }
        } catch (Exception e) {
            log.error("MQ发送失败，执行降级: topic={}, key={}, err={}", topic, key, e.getMessage());
            RetryMsgWrapper wrapper = new RetryMsgWrapper(topic, tag, key, redisKey, JSONUtil.toJsonStr(message),StrUtil.maxLength(e.toString(), 200));
            saveToRedis(wrapper);
        }
    }

    /**
     * 【场景1：最高可靠性】重试发送 (Job专用)
     * 优化点：直接使用 wrapper 里的 msgBody (String) 发送，不再需要泛型 T
     */
    public void sendRetry(RetryMsgWrapper wrapper) {
        String destination = buildDestination(wrapper.getTopic(), wrapper.getTag());

        // 🔥 核心修改：直接发送 String 类型的 payload
        // 只要消费者是用 JSONUtil.toBean 解析的，发对象和发 JSON 字符串效果一样
        Message<String> payload = buildPayload(wrapper.getKey(), wrapper.getMsgBody());

        try {
            // log.debug("mq重试发送: topic={}, key={}", wrapper.getTopic(), wrapper.getKey());
            SendResult sendResult = rocketMQTemplate.syncSend(destination, payload);

            if (SendStatus.SEND_OK.equals(sendResult.getSendStatus())) {
                log.info("MQ重试成功: key={}, msgId={}", wrapper.getKey(), sendResult.getMsgId());
            } else {
                log.error("MQ重试状态异常: key={}, status={}", wrapper.getKey(), sendResult.getSendStatus());
                handleRetryFail(wrapper, "SendStatus: " + sendResult.getSendStatus());
            }
        } catch (Exception e) {
            log.error("MQ重试失败: topic={}, key={}, err={}", wrapper.getTopic(), wrapper.getKey(), e.getMessage());
            handleRetryFail(wrapper, StrUtil.maxLength(e.toString(), 200));
        }
    }

    /**
     * 【场景2：普通异步】
     */
    public <T> void sendAsync(String topic, String tag, String key, T message) {
        if (StrUtil.isBlank(key)) key = IdUtil.fastSimpleUUID();
        String destination = buildDestination(topic, tag);
        Message<T> payload = buildPayload(key, message);
        String finalKey = key;

        rocketMQTemplate.asyncSend(destination, payload, new SendCallback() {
            @Override
            public void onSuccess(SendResult sendResult) {
                log.info("MQ异步发送成功: key={}, msgId={}", finalKey, sendResult.getMsgId());
            }
            @Override
            public void onException(Throwable throwable) {
                log.warn("MQ异步发送失败: topic={}, key={}", topic, finalKey);
            }
        });
    }

    /**
     * 【场景3：极致性能】
     */
    public <T> void sendOneWay(String topic, String tag, String key, T message) {
        if (StrUtil.isBlank(key)) key = IdUtil.fastSimpleUUID();
        String destination = buildDestination(topic, tag);
        Message<T> payload = buildPayload(key, message);
        rocketMQTemplate.sendOneWay(destination, payload);
    }

    /**
     * 【场景4：顺序消费，适用于点赞等场景】
     */
    public <T> void sendOrderly(String topic, String tag, String key, String hashKey,T message) {
        if (StrUtil.isBlank(key)) key = IdUtil.fastSimpleUUID();
        String destination = buildDestination(topic, tag);
        Message<T> payload = buildPayload(key, message);
        try {
            // log.debug("mq顺序发送: topic={}, key={}, hashKey={}", topic, key, hashKey);

            // syncSendOrderly
            // RocketMQ 会根据 hashKey 取模，选择固定的 Queue
            SendResult sendResult = rocketMQTemplate.syncSendOrderly(destination, payload, hashKey);

            if (SendStatus.SEND_OK.equals(sendResult.getSendStatus())) {
                log.info("MQ顺序发送成功: key={}, msgId={}, queueId={}", key, sendResult.getMsgId(), sendResult.getMessageQueue().getQueueId());
            } else {
                // 只有发送状态不是 OK 才报错
                log.error("MQ顺序发送状态异常: key={}, status={}", key, sendResult.getSendStatus());
                throw new RuntimeException("MQ SendStatus Exception: " + sendResult.getSendStatus());
            }
        } catch (Exception e) {
            log.error("MQ顺序发送失败，抛出异常阻断业务: topic={}, key={}, err={}", topic, key, e.getMessage());
            // 因为如果是网络问题导致发不出去，存 Redis 稍后重试会导致乱序
            // 必须抛出异常，让 Controller 层捕获并回滚 Redis 的点赞状态
            throw new RuntimeException("MQ Orderly Send Error", e);
        }
    }

    /**
     * 【场景5：普通同步】
     */
    public <T> void sendSync(String topic, String tag, String key, T message) {
        if (StrUtil.isBlank(key)) key = IdUtil.fastSimpleUUID();
        String destination = buildDestination(topic, tag);
        Message<T> payload = buildPayload(key, message);
        try {
            // 4. 执行同步发送，建议显式指定超时时间（例如 3000ms）
            rocketMQTemplate.syncSend(destination, payload, 3000);
        } catch (Exception e) {
            // 5. 这里不要静默处理异常，必须向上抛出
            // 这样外层的 handleDispatch 方法才能捕获异常，从而防止 Redis 脏标记被删除
            log.error("RocketMQ 同步发送失败, topic: {}, key: {}, err: {}", topic, key, e.getMessage());
            throw new RuntimeException("MQ发送失败，触发定时任务重试", e);
        }
    }

    // --- 私有辅助方法 ---

    /**
     * 处理重试失败逻辑：更新次数和原因，重新入列
     */
    private void handleRetryFail(RetryMsgWrapper wrapper, String reason) {
        wrapper.setReason(reason);
        wrapper.setRetryCount(wrapper.getRetryCount() + 1);
        saveToRedis(wrapper);
    }

    private void saveToRedis(RetryMsgWrapper wrapper) {
        try {
            long now = System.currentTimeMillis();
            long nextTime = now + RetryStrategy.getDelayMills(wrapper.getRetryCount());
            // 使用 wrapper 内部携带的 redisKey
            // todo 过期时间
            stringRedisTemplate.opsForZSet().add(wrapper.getRedisKey(), JSONUtil.toJsonStr(wrapper), nextTime);
            log.info("MQ消息降级入Redis: key={}, count={}", wrapper.getKey(), wrapper.getRetryCount());
        } catch (Exception e) {
            log.error("ALARM: 严重故障！Redis写入失败, 消息丢失！Key={}", wrapper.getKey(), e);
        }
    }

    private <T> Message<T> buildPayload(String key, T message) {
        return MessageBuilder
                .withPayload(message)
                .setHeader(RocketMQHeaders.KEYS, key)
                .build();
    }

    private String buildDestination(String topic, String tag) {
        String realTopic = reBuildTopic(topic);
        if (StrUtil.isBlank(tag)) {
            return realTopic;
        }
        return realTopic + ":" + tag;
    }

    private String reBuildTopic(String topic) {
        return topic;
    }
}
package ljl.bilibili.movicommonmq.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.json.JSONUtil;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyContext;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.apache.rocketmq.spring.core.RocketMQPushConsumerLifecycleListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 批量消费者模板 (追求高吞吐)
 * 1. 不包含 Redis 防重 (性能损耗太大，建议依赖 DB 唯一索引)
 * 2. 支持监控与报警
 * 3. 建议泛型使用 String
 *
 * 实现原理：在 prepareStart 中覆盖框架默认的 listener，
 * 直接注册原生 MessageListenerConcurrently，绕过框架的 Jackson 反序列化。
 */
@Slf4j
public abstract class MqBatchConsumerTemplate<T> implements RocketMQListener<MessageExt>, RocketMQPushConsumerLifecycleListener {

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Value("${spring.mail.username:alert@yourcompany.com}")
    private String alertFromEmail;
    @Value("${mq.alert.email:admin@yourcompany.com}")
    private String alertToEmail;

    private static final String METRIC_NAME_TOTAL = "mq.consume.batch.total";
    private static final String METRIC_NAME_TIME = "mq.consume.batch.time";

    private final Class<T> messageType;

    @SuppressWarnings("unchecked")
    public MqBatchConsumerTemplate() {
        Type superclass = this.getClass().getGenericSuperclass();
        if (superclass instanceof ParameterizedType) {
            messageType = (Class<T>) ((ParameterizedType) superclass).getActualTypeArguments()[0];
        } else {
            messageType = (Class<T>) Object.class;
        }
    }

    @Override
    public void onMessage(MessageExt message) {
        // 不会被调用，因为 prepareStart 中已覆盖了原生 listener
    }

    @Override
    public void prepareStart(DefaultMQPushConsumer consumer) {
        consumer.setConsumeMessageBatchMaxSize(getBatchMaxSize());
        consumer.setPullBatchSize(getPullBatchSize());

        // 覆盖框架默认的 listener，直接拿原生 List<MessageExt>，不经过 Jackson 反序列化
        consumer.registerMessageListener((MessageListenerConcurrently) (msgs, context) -> {
            if (CollUtil.isEmpty(msgs)) {
                return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
            }

            Timer.Sample sample = Timer.start(meterRegistry);
            String topic = msgs.get(0).getTopic();
            String status = "UNKNOWN";

            log.info("MQ批量消费开始 [Topic:{}] [Size:{}]", topic, msgs.size());

            try {
                List<T> validDataList = new ArrayList<>();
                for (MessageExt msg : msgs) {
                    String body = new String(msg.getBody(), StandardCharsets.UTF_8);
                    T data = parseMessage(body);
                    if (data != null) {
                        validDataList.add(data);
                    }
                }

                executeBatch(validDataList, msgs);

                status = "SUCCESS";
                log.info("MQ批量消费成功 [Topic:{}] [Size:{}]", topic, msgs.size());
                return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;

            } catch (Exception e) {
                status = "ERROR";
                log.error("MQ批量消费失败，准备重试整个批次 [Topic:{}]", topic, e);
                sendAlert(topic, msgs.size(), e);
                return ConsumeConcurrentlyStatus.RECONSUME_LATER;
            } finally {
                recordMetric(topic, msgs.size(), status, sample);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private T parseMessage(String json) {
        try {
            if (messageType.equals(String.class)) {
                return (T) json;
            }
            return JSONUtil.toBean(json, messageType);
        } catch (Exception e) {
            log.warn("批量消费中发现格式错误消息，已跳过: {}", json);
            return null;
        }
    }

    private void recordMetric(String topic, int count, String status, Timer.Sample sample) {
        try {
            sample.stop(Timer.builder(METRIC_NAME_TIME).tag("topic", topic).tag("status", status).register(meterRegistry));
            Counter.builder(METRIC_NAME_TOTAL).tag("topic", topic).tag("status", status).register(meterRegistry).increment(count);
        } catch (Exception e) { /* ignore */ }
    }

    private void sendAlert(String topic, int size, Exception e) {
        if (mailSender == null) return;
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(alertFromEmail);
            msg.setTo(alertToEmail);
            msg.setSubject("【MQ批量告警】" + topic);
            msg.setText("Topic: " + topic + "\nBatch Size: " + size + "\nError: " + e.getMessage());
            mailSender.send(msg);
        } catch (Exception ex) { /* ignore */ }
    }

    // --- 子类实现 ---
    protected abstract void executeBatch(List<T> dataList, List<MessageExt> originalMsgs);

    /** 单次消费最大批量，子类可覆盖，默认 32 */
    protected int getBatchMaxSize() { return 32; }

    /** 单次拉取批量，子类可覆盖，默认 32 */
    protected int getPullBatchSize() { return 32; }
}

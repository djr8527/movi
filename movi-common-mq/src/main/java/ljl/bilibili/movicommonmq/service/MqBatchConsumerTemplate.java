package ljl.bilibili.movicommonmq.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.json.JSONUtil;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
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
 */
@Slf4j
public abstract class MqBatchConsumerTemplate<T> implements RocketMQListener<List<MessageExt>>, RocketMQPushConsumerLifecycleListener {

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
    public void onMessage(List<MessageExt> messages) {
        if (CollUtil.isEmpty(messages)) return;

        // 1. 监控计时
        Timer.Sample sample = Timer.start(meterRegistry);
        String topic = messages.get(0).getTopic();
        String status = "UNKNOWN";

        log.info("MQ批量消费开始 [Topic:{}] [Size:{}]", topic, messages.size());

        try {
            // 2. 预处理数据 (解析)
            List<T> validDataList = new ArrayList<>();
            // 如果泛型是 String，我们把原始 List<MessageExt> 也传给子类，方便子类拿 Tag
            for (MessageExt msg : messages) {
                String body = new String(msg.getBody(), StandardCharsets.UTF_8);
                T data = parseMessage(body);
                if (data != null) {
                    validDataList.add(data);
                }
            }

            // 3. 执行批量业务
            // 我们把 解析后的数据 和 原始消息列表 都传给业务层
            // 原始消息列表用于获取 Tag 或者 Keys
            executeBatch(validDataList, messages);

            status = "SUCCESS";
            log.info("MQ批量消费成功 [Topic:{}] [Size:{}]", topic, messages.size());

        } catch (Exception e) {
            status = "ERROR";
            log.error("MQ批量消费失败，准备重试整个批次 [Topic:{}]", topic, e);
            // 批量消费的痛点：要么全部重试，要么自己处理部分失败。
            // 这里选择抛出异常，让 RocketMQ 重新投递整个批次 (最安全，但可能会有重复消费，需 DB 幂等保证)
            handleException(e, topic, messages);
        } finally {
            // 4. 记录监控
            recordMetric(topic, messages.size(), status, sample);
        }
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

    private void handleException(Exception e, String topic, List<MessageExt> msgs) {
        // 如果是不可恢复的异常（如数据库挂了），发送报警
        // 注意：批量重试次数不好拿（每个消息可能不同），这里简化处理
        sendAlert(topic, msgs.size(), e);
        throw new RuntimeException(e); // 抛出异常触发重试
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
    /**
     * @param dataList 解析好的数据列表 (如果是 String 泛型，这里是 JSON 列表)
     * @param originalMsgs 原始消息列表 (用于获取 Tag, Keys)
     */
    protected abstract void executeBatch(List<T> dataList, List<MessageExt> originalMsgs);

    @Override
    public void prepareStart(DefaultMQPushConsumer consumer) {
        // 设置一个默认值，比如 32
        consumer.setConsumeMessageBatchMaxSize(32);
        consumer.setPullBatchSize(32);
    }
}

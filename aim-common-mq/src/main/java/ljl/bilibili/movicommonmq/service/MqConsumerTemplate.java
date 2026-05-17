package ljl.bilibili.movicommonmq.service;

import cn.hutool.core.exceptions.ExceptionUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONException;
import cn.hutool.json.JSONUtil;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import ljl.bilibili.movicommonmq.constant.MqConstant;
import ljl.bilibili.movicommonmq.mapper.MqErrorLogMapper;
import ljl.bilibili.movicommonmq.model.entity.MqErrorLog;
import ljl.bilibili.movicommonmq.util.RocketMQContext;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import javax.annotation.Resource;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * RocketMQ 消费端模板抽象类
 * 核心功能
 * 1.自动反序列化
 * 2.统一日志打印
 * 3.幂等防重（redis+db多重防重）
 * 4.统一异常处理
 *
 * @param <T> 消息实体类型
 */
@Slf4j
public abstract class MqConsumerTemplate<T> implements RocketMQListener<MessageExt> {
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private MqErrorLogMapper mqErrorLogMapper;

    // --- 监控组件 ---
    @Autowired
    private MeterRegistry meterRegistry; // Grafana 指标注册表

    // --- 报警组件 ---
    @Autowired(required = false)
    private JavaMailSender mailSender; // 邮件发送器

    @Value("${spring.mail.username:alert@yourcompany.com}")
    private String alertFromEmail;
    @Value("${mq.alert.email:admin@yourcompany.com}")
    private String alertToEmail;

    // --- 常量 ---
    private static final String STATUS_RUNNING = "RUNNING";
    private static final String STATUS_SUCCESS = "SUCCESS";
    private static final int MAX_RETRY_TIMES = 16;
    private static final String METRIC_NAME_TOTAL = "mq.consume.total";
    private static final String METRIC_NAME_TIME = "mq.process.time";

    private final Class<T> messageType;

    @SuppressWarnings("unchecked")
    public MqConsumerTemplate() {
        // 递归向上查找泛型参数，支持多层继承（如 SyncConsumer -> BaseConsumer -> MqConsumerTemplate<T>）
        Type type = this.getClass().getGenericSuperclass();
        while (type != null && !(type instanceof ParameterizedType)) {
            if (type instanceof Class) {
                type = ((Class<?>) type).getGenericSuperclass();
            } else {
                break;
            }
        }
        if (type instanceof ParameterizedType) {
            messageType = (Class<T>) ((ParameterizedType) type).getActualTypeArguments()[0];
        } else {
            messageType = (Class<T>) Object.class;
        }
    }

    @Override
    public final void onMessage(MessageExt messageExt) {
        String msgId = messageExt.getMsgId();
        String key = messageExt.getKeys();
        String tag = messageExt.getTags();
        String topic = messageExt.getTopic();
        String monitorStatus = "UNKNOWN"; // 监控状态标签

        RocketMQContext.setRetryTimes(messageExt.getReconsumeTimes());

        // 1. 监控计时开始
        Timer.Sample sample = Timer.start(meterRegistry);

        if (StrUtil.isBlank(key)) {
            log.warn("MQ消息Key为空，将msgId作为key,msgId={}, topic={}", msgId, topic);
            key = msgId;
            recordMetric(topic, tag, "FAIL_NO_KEY", sample);
            // throw new RuntimeException("Message Key cannot be blank"); // 抛出异常触发重试
        }

        String redisKey = MqConstant.MQ_DEDUP_KEY + this.getClass().getSimpleName() + ":" + topic + ":" + key;
        log.info("MQ消费开始 [Topic:{}][Tag:{}][Key:{}][Retry:{}]", topic, tag, key, messageExt.getReconsumeTimes());

        try {
            // 2. Redis 幂等检查 (第一层)
            if (needRedisDedup()) {
                if (isRedisDuplicated(redisKey)) {
                    monitorStatus = "SKIPPED_REDIS";
                    log.info("MQ消息幂等跳过(Redis) [Topic:{}][Tag:{}][Key:{}]", topic, tag, key);
                    return; // 幂等跳过
                }
            }

            // 3. DB 幂等检查 (第二层)
            if (needDbDedup() && isDbDuplicated(key)) {
                updateRedisToSuccess(redisKey);
                monitorStatus = "SKIPPED_DB";
                log.info("MQ消息幂等跳过(DB) [Topic:{}][Tag:{}][Key:{}]", topic, tag, key);
                return; // 幂等跳过
            }

            // 4. 解析消息
            byte[] body = messageExt.getBody();
            if (body == null || body.length == 0) {
                releaseLock(redisKey);
                monitorStatus = "SKIPPED_EMPTY";
                return;
            }

            String rawJson = new String(body, StandardCharsets.UTF_8);
            T message = parseMessage(rawJson); // 核心解析逻辑

            if (message == null) {
                // 如果解析失败（且不是因为抛异常），说明是致命格式错误，直接丢弃或死信
                monitorStatus = "FAIL_PARSE";
                releaseLock(redisKey);
                return;
            }

            // 5. 执行业务逻辑
            execute(message, messageExt);

            // 6. 成功善后
            if (needRedisDedup()) {
                updateRedisToSuccess(redisKey);
            }
            monitorStatus = "SUCCESS";
            log.info("MQ消费成功 [Key:{}]", key);

        } catch (Exception e) {
            monitorStatus = "ERROR";
            handleException(e, key, messageExt, redisKey);
            // handleException 可能会 re-throw 异常，所以 finally 块记录监控很重要
        } finally {
            // 7. 记录监控指标 (Grafana)
            recordMetric(topic, tag, monitorStatus, sample);
        }
    }

    // --- 核心解析方法优化 ---
    @SuppressWarnings("unchecked")
    private T parseMessage(String messageJson) {
        try {
            // 最佳实践：如果是 String 类型，直接返回，不走 JSON 解析
            if (messageType.equals(String.class)) {
                return (T) messageJson;
            }
            return JSONUtil.toBean(messageJson, messageType);
        } catch (Exception e) {
            log.error("消息反序列化失败，请检查 JSON 格式。JSON:{}", messageJson, e);
            return null; // 返回 null 将导致消息被丢弃或跳过，可视情况改为抛异常
        }
    }

    // --- 异常处理与报警 ---
    private void handleException(Exception e, String key, MessageExt messageExt, String redisKey) {
        int retryTimes = messageExt.getReconsumeTimes();
        log.error("MQ消费异常 [Key:{}] Retry:{}", key, retryTimes, e);

        // A. 致命错误 -> 报警并 ACK
        if (isUnrecoverableError(e)) {
            sendAlert(key, "不可恢复异常", e, messageExt);
            releaseLock(redisKey);
            return;
        }

        // B. 重试耗尽 -> 死信入库 + 报警 + ACK
        if (retryTimes >= MAX_RETRY_TIMES) {
            log.error("重试次数耗尽，进入死信处理。Key={}", key);
            try {
                // 1. 尝试调用子类回调
                T message = parseMessage(new String(messageExt.getBody(), StandardCharsets.UTF_8));
                if (message != null) onMaxRetryReached(message, e);

                // 2. 落库 (如果落库失败，必须抛异常让 MQ 继续重试，不能丢消息)
                saveErrorToDb(messageExt, e);

                // 3. 报警
                sendAlert(key, "重试耗尽，进入死信", e, messageExt);

            } catch (Exception ex) {
                log.error("死信处理失败 (DB/Callback)，强制抛出异常等待下次重试。Key={}", key, ex);
                throw new RuntimeException("Dead Letter Handle Failed", ex);
            }

            releaseLock(redisKey); // 清理锁，允许人工手动重试
            return;
        }

        // C. 普通异常 -> 删锁，抛异常触发 MQ 重试
        releaseLock(redisKey);
        throw new RuntimeException(e);
    }

    // --- 邮件报警 ---
    private void sendAlert(String key, String type, Exception e, MessageExt msg) {
        if (mailSender == null) return;
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(alertFromEmail);
            message.setTo(alertToEmail);
            message.setSubject("【MQ告警】" + type + " - " + msg.getTopic());
            message.setText("Topic: " + msg.getTopic() + "\n" +
                    "Tag: " + msg.getTags() + "\n" +
                    "Key: " + key + "\n" +
                    "MsgID: " + msg.getMsgId() + "\n" +
                    "Error: " + e.getMessage() + "\n\n" +
                    "Stack Trace:\n" + ExceptionUtil.stacktraceToString(e, 500));
            mailSender.send(message);
        } catch (Exception ex) {
            log.error("报警邮件发送失败", ex);
        }
    }

    // --- 监控埋点 ---
    private void recordMetric(String topic, String tag, String status, Timer.Sample sample) {
        try {
            // 记录耗时
            sample.stop(Timer.builder(METRIC_NAME_TIME)
                    .tag("topic", topic)
                    .tag("status", status)
                    .register(meterRegistry));
            // 记录计数
            Counter.builder(METRIC_NAME_TOTAL)
                    .tag("topic", topic)
                    .tag("tag", tag == null ? "NULL" : tag)
                    .tag("status", status)
                    .register(meterRegistry)
                    .increment();
        } catch (Exception e) {
            // ignore metrics error
        }
    }

    // --- 辅助方法 ---
    private boolean isRedisDuplicated(String redisKey) {
        try {
            Boolean flag = stringRedisTemplate.opsForValue().setIfAbsent(redisKey, STATUS_RUNNING, getDedupExpireTime(), getDedupExpireTimeUnit());
            if (Boolean.FALSE.equals(flag)) {
                String val = stringRedisTemplate.opsForValue().get(redisKey);
                return STATUS_RUNNING.equals(val) || STATUS_SUCCESS.equals(val);
            }
            return false;
        } catch (Exception e) {
            log.error("Redis异常，降级处理", e);
            return false;
        }
    }

    private void updateRedisToSuccess(String redisKey) {
        try { stringRedisTemplate.opsForValue().set(redisKey, STATUS_SUCCESS, getDedupExpireTime(), getDedupExpireTimeUnit()); } catch (Exception e) { log.error("Redis update fail", e); }
    }

    private void releaseLock(String redisKey) {
        try { stringRedisTemplate.delete(redisKey); } catch (Exception e) { log.error("Redis delete fail", e); }
    }

    private void saveErrorToDb(MessageExt msg, Exception e) {
        MqErrorLog log = new MqErrorLog();
        log.setMsgId(msg.getMsgId());
        log.setMsgKey(msg.getKeys());
        log.setTopic(msg.getTopic());
        log.setPayload(new String(msg.getBody()));
        log.setExceptionMsg(StrUtil.sub(e.getMessage(), 0, 1500));
        log.setRetryTimes(msg.getReconsumeTimes());
        mqErrorLogMapper.insert(log);
    }

    private boolean isUnrecoverableError(Exception e) {
        return e instanceof IllegalArgumentException; // 根据业务扩展
    }

    // --- 子类必须实现的方法 ---
    protected abstract void execute(T message); // 这个方法必须保留，但在 Best Practice 下可能留空

    // 允许子类覆盖此方法获取 MessageExt (Best Practice 推荐覆盖这个)
    protected void execute(T message, MessageExt ext) {
        execute(message);
    }

    protected boolean needRedisDedup() { return true; }
    protected boolean needDbDedup() { return false; }
    protected boolean isDbDuplicated(String key) { return false; }
    protected void onMaxRetryReached(T message, Exception e) {}
    protected long getDedupExpireTime() { return 7; }
    protected TimeUnit getDedupExpireTimeUnit() { return TimeUnit.DAYS; }
}
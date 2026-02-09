package ljl.bilibili.movicommonmq.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import ljl.bilibili.movicommonmq.mapper.MqProduceDeadLetterMapper;
import ljl.bilibili.movicommonmq.model.dto.RetryMsgWrapper;
import ljl.bilibili.movicommonmq.model.entity.MqProduceDeadLetter;
import ljl.bilibili.movicommonmq.util.RetryStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Set;

@Slf4j
@Component
public class MessageRetryManager {
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private MqSender mqSender;
    @Resource
    private MqProduceDeadLetterMapper mqProduceDeadLetterMapper;

    /**
     * 通用的重试执行模板
     * @param redisKey redisKey Redis ZSet 的 Key
     * @param jobName  任务名称（用于日志）
     */
    public void executeRetry(String redisKey, String jobName) {
        long now = System.currentTimeMillis();

        // 2. 批量获取到期任务 (Score <= now)
        // 建议一次取 20~50 条，避免单次循环耗时过长导致 Job 超时
        Set<String> msgJsons = stringRedisTemplate.opsForZSet().rangeByScore(redisKey, 0, now, 0, 50);

        if (CollUtil.isEmpty(msgJsons)) {
            return;
        }

        log.debug("[{}] 扫描到需重试任务 {} 条", jobName, msgJsons.size());

        for (String msgJson : msgJsons) {
            try {
                // 2. 分布式防重：先删后处理
                Long removeCount = stringRedisTemplate.opsForZSet().remove(redisKey, msgJson);
                // todo 低概率，如果此时redis宕机，还没处理，redis也没数据，消息丢失了-> lua将消息备份后删除，处理完后就备份删除
                if (removeCount != null && removeCount > 0) {
                    processSingleMessage(msgJson);
                }
            } catch (Exception e) {
                log.error("[{}] 重试任务处理异常, 数据: {}", jobName, msgJson, e);
            }
        }
    }

    private void processSingleMessage(String msgJson) {
        RetryMsgWrapper wrapper;
        try {
            wrapper = JSONUtil.toBean(msgJson, RetryMsgWrapper.class);
        } catch (Exception e) {
            log.error("重试消息反序列化失败，疑似坏数据，已丢弃。Json={}", msgJson);
            // 解析都失败了，没法处理，直接丢弃（因为已经被 remove 了）
            // 如果想稳妥点，可以 insert 到一张 "脏数据表"
            return;
        }

        // 4. 检查是否达到最大重试次数
        if (wrapper.getRetryCount() >= RetryStrategy.MAX_RETRY_TIMES) {
            handleDeadLetter(wrapper);
            return;
        }

        // 5. 发送重试
        // 注意：这里不需要再把消息“放回”Redis。
        // 因为如果 sendRetry 成功，消息就进 MQ 了，Redis 里本身就被删除了，流程结束。
        // 如果 sendRetry 失败，MqSender 内部会 catch 异常并把它重新写回 Redis (retryCount+1)。
        mqSender.sendRetry(wrapper);
    }

    private void handleDeadLetter(RetryMsgWrapper wrapper) {
        log.error("死信告警！消息已到达最大重试次数: key={}, reason={}", wrapper.getKey(), wrapper.getReason());

        // 6. 入库死信表 (使用转换工具)
        MqProduceDeadLetter entity = convertToDeadLetterEntity(wrapper);
        mqProduceDeadLetterMapper.insert(entity);

        // TODO: 这里可以接入钉钉/飞书机器人报警
        // dingTalkService.sendAlarm("死信告警", wrapper.getKey());
    }

    /**
     * DTO 转 Entity 辅助方法
     */
    private MqProduceDeadLetter convertToDeadLetterEntity(RetryMsgWrapper wrapper) {
        MqProduceDeadLetter entity = new MqProduceDeadLetter();
        entity.setTopic(wrapper.getTopic());
        entity.setTags(wrapper.getTag());
        entity.setMsgKey(wrapper.getKey());
        entity.setMsgBody(wrapper.getMsgBody()); // 直接存 JSON 字符串
        entity.setRetryCount(wrapper.getRetryCount());
        entity.setStatus(2); // 2-已废弃/死信
        // 截断错误原因，防止爆库
        entity.setErrorReason(StrUtil.maxLength(wrapper.getReason(), 2000));
        return entity;
    }
}

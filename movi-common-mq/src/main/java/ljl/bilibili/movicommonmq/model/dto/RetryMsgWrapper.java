package ljl.bilibili.movicommonmq.model.dto;

import ljl.bilibili.movicommonmq.mapper.MqProduceDeadLetterMapper;
import ljl.bilibili.movicommonmq.model.entity.MqProduceDeadLetter;
import lombok.Data;
import java.io.Serializable;

@Data
public class RetryMsgWrapper implements Serializable {
    private static final long serialVersionUID = 1L;

    // 发送元数据
    private String topic;
    private String tag;
    private String key;
    private String redisKey;

    /**
     * 原始业务消息数据
     */
    private String msgBody;
    /**
     * 重试次数
     */
    private Integer retryCount;
    /**
     * 最后一次重试原因
     */
    private String reason;

    /**
     * 快捷构造器，第一次重试时使用
     */
    public RetryMsgWrapper(String topic,String tag,String key,String redisKey,String msgBody,String reason){
        this.topic = topic;
        this.tag = tag;
        this.key = key;
        this.redisKey = redisKey;
        this.msgBody = msgBody;
        this.retryCount = 0;
        this.reason = reason;
    }

    public static MqProduceDeadLetter toEntity(RetryMsgWrapper wrapper,Integer status){
        return new MqProduceDeadLetter(
                null,
                wrapper.getTopic(),
                wrapper.getTag(),
                wrapper.getKey(),
                wrapper.getMsgBody(),
                status,
                wrapper.getRetryCount(),
                wrapper.getReason(),
                null,
                null);
    }
}

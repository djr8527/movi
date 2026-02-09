package ljl.bilibili.movivideointeract.consumer;


import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.movivideointeract.constant.InteractConstant;
import ljl.bilibili.movivideointeract.model.message.LikeMessage;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

@Component
@RocketMQMessageListener(
        consumerGroup = InteractConstant.ROCKETMQ_CONSUMER_GROUP_LIKE_NOTICE,
        topic = InteractConstant.ROCKETMQ_TOPIC_LIKE,
        selectorExpression = InteractConstant.ROCKETMQ_TAG_LIKE)
public class LikeNoticeConsumer extends MqConsumerTemplate<LikeMessage>{
    /**
     *
     * todo 订阅点赞消息，负责将消息组装起来发给消息通知中心处理
     * @param message 点赞消息
     */
    @Override
    protected void execute(LikeMessage message) {


    }
}

package ljl.bilibili.movivideointeract.consumer;

import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.movivideointeract.constant.InteractConstant;
import ljl.bilibili.movivideointeract.model.message.CommentMessage;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

@Component
@RocketMQMessageListener(
        consumerGroup = InteractConstant.ROCKETMQ_CONSUMER_GROUP_COMMENT_NOTICE,
        topic = InteractConstant.ROCKETMQ_TOPIC_COMMENT,
        selectorExpression = InteractConstant.ROCKETMQ_TAG_COMMENT)
public class CommentNoticeConsumer extends MqConsumerTemplate<CommentMessage> {
    /**
     * 评论通知
     * @param message
     */
    @Override
    protected void execute(CommentMessage message) {

    }
}

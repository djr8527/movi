package ljl.bilibili.movivideointeract.consumer;


import ljl.bilibili.movicommonmq.constant.NoticeMqConstant;
import ljl.bilibili.movicommonmq.model.dto.NoticeMessage;
import ljl.bilibili.movicommonmq.model.enums.NoticeTargetTypeEnum;
import ljl.bilibili.movicommonmq.model.enums.NoticeTypeEnum;
import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.movicommonmq.service.MqSender;
import ljl.bilibili.movivideointeract.constant.InteractConstant;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.message.LikeMessage;
import ljl.bilibili.util.DateTimeUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Slf4j
@Component
@RocketMQMessageListener(
        consumerGroup = InteractConstant.ROCKETMQ_CONSUMER_GROUP_LIKE_NOTICE,
        topic = InteractConstant.ROCKETMQ_TOPIC_LIKE,
        selectorExpression = InteractConstant.ROCKETMQ_TAG_LIKE)
public class LikeNoticeConsumer extends MqConsumerTemplate<LikeMessage>{
    @Resource
    private MqSender mqSender;
    /**
     *
     * 订阅点赞消息，负责将消息组装起来发给消息通知中心处理
     * @param message 点赞消息
     */
    @Override
    protected void execute(LikeMessage message) {
        // 自己给自己点赞不发通知
        if (message.getUserId().equals(message.getAuthorId())) {
            return;
        }
        NoticeMessage noticeMessage = NoticeMessage.builder()
                .type(NoticeTypeEnum.LIKE.getCode())
                .senderId(message.getUserId())
                .receiverId(message.getAuthorId())
                .targetId(message.getTargetId())
                .targetType(getNoticeTargetType(message.getTargetType()))
                .extra("")
                .timestamp(DateTimeUtils.toEpochMilli(message.getCreateTime()))
                .build();
        String topic = NoticeMqConstant.ROCKETMQ_TOPIC_NOTICE_CENTER;
        String tag = NoticeMqConstant.ROCKETMQ_TAG_LIKE;
        String key = String.valueOf(message.getTargetId());
        try {
            mqSender.sendOneWay(topic,tag,key,noticeMessage);
        } catch (Exception e) {
            log.error("通知发送失败，请检查mq配置，业务类型:点赞,业务id:{}", message.getTargetId(), e);
        }
    }

    private Integer getNoticeTargetType(BizContentType contentType){
        if(BizContentType.BIZ_VIDEO.equals(contentType)){
            return NoticeTargetTypeEnum.VIDEO.getCode();
        }else if(BizContentType.BIZ_COMMENT.equals(contentType)){
            return NoticeTargetTypeEnum.COMMENT.getCode();
        }else{
            return NoticeTargetTypeEnum.UNKNOWN.getCode();
        }
    }
}

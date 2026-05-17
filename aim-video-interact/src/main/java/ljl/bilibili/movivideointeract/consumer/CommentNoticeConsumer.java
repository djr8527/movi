package ljl.bilibili.movivideointeract.consumer;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.json.JSONUtil;
import ljl.bilibili.movicommonmq.constant.NoticeMqConstant;
import ljl.bilibili.movicommonmq.model.dto.CommentMessageContentDTO;
import ljl.bilibili.movicommonmq.model.dto.NoticeMessage;
import ljl.bilibili.movicommonmq.model.enums.NoticeTargetTypeEnum;
import ljl.bilibili.movicommonmq.model.enums.NoticeTypeEnum;
import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.movicommonmq.service.MqSender;
import ljl.bilibili.movivideointeract.constant.InteractConstant;
import ljl.bilibili.movivideointeract.model.message.CommentMessage;
import ljl.bilibili.util.DateTimeUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Component
@RocketMQMessageListener(
        consumerGroup = InteractConstant.ROCKETMQ_CONSUMER_GROUP_COMMENT_NOTICE,
        topic = InteractConstant.ROCKETMQ_TOPIC_COMMENT,
        selectorExpression = InteractConstant.ROCKETMQ_TAG_COMMENT)
@Slf4j
public class CommentNoticeConsumer extends MqConsumerTemplate<CommentMessage> {
    @Resource
    private MqSender mqSender;

    /**
     * 订阅评论消息，负责将消息组装起来发给消息通知中心处理
     *
     * @param message 评论消息
     */
    @Override
    protected void execute(CommentMessage message) {
        // 自己给自己评论不发通知
        if (message.getUserId().equals(message.getReplyToUserId())) {
            return;
        }
        Long targetId = (message.getTopId() == null || message.getTopId() == 0) ? message.getVideoId() : message.getParentId();
        Integer targetType = (message.getTopId() == null || message.getTopId() == 0) ? NoticeTargetTypeEnum.VIDEO.getCode() : NoticeTargetTypeEnum.COMMENT.getCode();
        NoticeMessage noticeMessage = NoticeMessage.builder()
                .type(NoticeTypeEnum.COMMENT.getCode())
                .senderId(message.getUserId())
                .receiverId(message.getReplyToUserId())
                .targetId(targetId)
                .targetType(targetType)
                .extra(getExtraWithMessageContent(message))
                .timestamp(DateTimeUtils.toEpochMilli(message.getCreateTime()))
                .build();
        String topic = NoticeMqConstant.ROCKETMQ_TOPIC_NOTICE_CENTER;
        String tag = NoticeMqConstant.ROCKETMQ_TAG_COMMENT;
        String key = String.valueOf(message.getCommentId());
        try {
            mqSender.sendOneWay(topic, tag, key, noticeMessage);
        } catch (Exception e) {
            log.error("通知发送失败，请检查mq配置，业务类型:评论,业务id:{}", targetId, e);
        }
    }

    private String getExtraWithMessageContent(CommentMessage message) {
        CommentMessageContentDTO contentDTO = BeanUtil.copyProperties(message, CommentMessageContentDTO.class);
        return JSONUtil.toJsonStr(contentDTO);
    }
}

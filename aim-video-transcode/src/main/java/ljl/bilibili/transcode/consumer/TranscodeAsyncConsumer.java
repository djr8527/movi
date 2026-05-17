package ljl.bilibili.transcode.consumer;

import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.movicommonmq.constant.MqConstant;
import ljl.bilibili.movicommonmq.model.dto.TranscodeMessage;
import ljl.bilibili.transcode.service.TranscodeService;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Slf4j
@Component
@RocketMQMessageListener(
        topic = MqConstant.ROCKETMQ_TOPIC_TRANSCODE,
        selectorExpression = MqConstant.ROCKETMQ_TAG_TRANSCODE_ASYNC,
        consumerGroup = MqConstant.ROCKETMQ_CONSUMER_GROUP_TRANSCODE_ASYNC)
public class TranscodeAsyncConsumer extends BaseTranscodeConsumer {

    @Resource
    private TranscodeService transcodeService;

    /**
     * 大文件异步转码，xxl-job定时轮询转码任务表
     *
     * @param message 转码消息实体
     */
    @Override
    public void execute(TranscodeMessage message) {
        transcodeService.updateTranscodeStatus(message.getFileMd5(), TranscodeStatus.WAITING_BIGFILE);
        transcodeService.getOrCreateTranscodeTask(
                message.getFileMd5(),
                message.getObjectSource(),
                message.getFileSize(),
                true);

        // 大文件直接返回ack，视作消费成功，由xxl-job定时轮询transcode任务表进行大文件转码
    }
}

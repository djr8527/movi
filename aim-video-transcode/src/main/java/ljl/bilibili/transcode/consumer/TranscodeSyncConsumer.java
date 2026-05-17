package ljl.bilibili.transcode.consumer;

import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.movicommonmq.constant.MqConstant;
import ljl.bilibili.movicommonmq.model.dto.TranscodeMessage;
import ljl.bilibili.transcode.entity.TranscodeTask;
import ljl.bilibili.transcode.service.TranscodeService;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Component
@RocketMQMessageListener(
        topic = MqConstant.ROCKETMQ_TOPIC_TRANSCODE,
        selectorExpression = MqConstant.ROCKETMQ_TAG_TRANSCODE_SYNC,
        consumerGroup = MqConstant.ROCKETMQ_CONSUMER_GROUP_TRANSCODE_SYNC)
public class TranscodeSyncConsumer extends BaseTranscodeConsumer {

    @Resource
    private TranscodeService transcodeService;
    @Resource(name = "smallFileTranscodeExecutor")
    private ThreadPoolTaskExecutor executor;

    /**
     * 小文件同步转码
     *
     * @param message 转码消息实体
     */
    @Override
    public void execute(TranscodeMessage message) {
        // rpc调用，修改file_meta表的状态，保证通知一定到达
        try {
            transcodeService.updateTranscodeStatus(message.getFileMd5(), TranscodeStatus.PROCESSING);
        } catch (Exception e) {
            log.warn("RPC更新视频状态失败，忽略异常，继续转码: md5={}", message.getFileMd5());
        }

        TranscodeTask taskEntity = transcodeService.getOrCreateTranscodeTask(
                message.getFileMd5(),
                message.getObjectSource(),
                message.getFileSize(),
                false);
        // 幂等跳过
        if(taskEntity == null) return;

        // 线程池 执行同步阻塞转码，如果投递过多，触发拒绝策略，避免内存耗尽
        Future<Boolean> future = null;
        try {
            future = executor.submit(()-> transcodeService.executeTranscode(taskEntity));
            Boolean success = future.get(10, TimeUnit.MINUTES);
            if(!success){
                throw new RuntimeException("转码业务失败");
            }
        } catch (RejectedExecutionException e) {
            log.warn("服务器繁忙，暂不处理小文件，退回 MQ 重试: {}", message.getFileMd5());
            throw new RuntimeException("Server Busy - Trigger MQ Retry", e);
        } catch (TimeoutException e) {
            log.error("转码严重超时，取消后台任务: {}", message.getFileMd5(), e);
            if (future != null) {
                future.cancel(true);
            }
            throw new RuntimeException("Transcode Timeout", e);
        } catch (Exception e) {
            log.error("转码异常", e);
            throw new RuntimeException("Transcode Failed", e);
        }
    }
}

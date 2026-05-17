package ljl.bilibili.video.consumer;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.model.dto.TranscodeDTO;
import ljl.bilibili.movicommonmq.constant.MqConstant;
import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.video.entity.FileMetaEntity;
import ljl.bilibili.video.mapper.FileMetaMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * 转码状态更新消费者：接收转码服务发来的状态更新消息，更新 file_meta 表的 transcoding_status
 * 替代原来的 Feign RPC 调用（VideoClient.updateTranscodeStatus）
 */
@Component
@Slf4j
@RocketMQMessageListener(
        topic = MqConstant.ROCKETMQ_TOPIC_TRANSCODE_CALLBACK,
        selectorExpression = MqConstant.ROCKETMQ_TAG_TRANSCODE_STATUS_UPDATE,
        consumerGroup = MqConstant.ROCKETMQ_CONSUMER_GROUP_TRANSCODE_STATUS_UPDATE)
public class TranscodeStatusUpdateConsumer extends MqConsumerTemplate<TranscodeDTO> {

    @Resource
    private FileMetaMapper fileMetaMapper;

    @Override
    public void execute(TranscodeDTO message) {
        String fileMd5 = message.getFileMd5();
        TranscodeStatus status = message.getStatus();

        LambdaUpdateWrapper<FileMetaEntity> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper
                .eq(FileMetaEntity::getFileMd5, fileMd5)
                .eq(FileMetaEntity::getTranscodingStatus, TranscodeStatus.INIT)
                .set(FileMetaEntity::getTranscodingStatus, status);
        int rows = fileMetaMapper.update(null, updateWrapper);

        if (rows > 0) {
            log.info("转码状态更新成功: fileMd5={}, status={}", fileMd5, status);
        } else {
            log.info("转码状态更新跳过（幂等或记录不存在）: fileMd5={}", fileMd5);
        }
    }

    @Override
    protected boolean needRedisDedup() {
        return false;
    }
}

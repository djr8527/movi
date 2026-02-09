package ljl.bilibili.transcode.consumer;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.model.dto.TranscodeDTO;
import ljl.bilibili.movicommonmq.model.dto.TranscodeMessage;
import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.transcode.entity.TranscodeTask;
import ljl.bilibili.transcode.mapper.TranscodeTaskMapper;
import ljl.bilibili.transcode.service.TranscodeService;
import lombok.extern.slf4j.Slf4j;

import javax.annotation.Resource;

@Slf4j
public abstract class BaseTranscodeConsumer extends MqConsumerTemplate<TranscodeMessage> {

    @Resource
    protected TranscodeTaskMapper transcodeTaskMapper; // protected 供子类使用
    @Resource
    protected TranscodeService transcodeService;

    @Override
    protected boolean needDbDedup() {
        return true;
    }

    @Override
    protected boolean isDbDuplicated(String key) {
        TranscodeTask task = transcodeTaskMapper.selectOne(new LambdaQueryWrapper<TranscodeTask>()
                .eq(TranscodeTask::getFileMd5, key));
        if (task == null) return false;
        // 只有成功的才算重复，处理中或失败的都需要放行给 execute 去处理(复活/避让)
        return TranscodeStatus.SUCCESS.equals(task.getStatus());
    }

    @Override
    protected void onMaxRetryReached(TranscodeMessage message, Exception e) {
        String fileMd5 = message.getFileMd5();
        log.error("消费重试耗尽，标记任务为FAIL。Md5={}", fileMd5, e);

        transcodeTaskMapper.update(null,
                new LambdaUpdateWrapper<TranscodeTask>()
                        .eq(TranscodeTask::getFileMd5, fileMd5)
                        .set(TranscodeTask::getStatus, TranscodeStatus.FAIL));

        TranscodeDTO dto = TranscodeDTO.builder()
                .fileMd5(fileMd5)
                .status(TranscodeStatus.FAIL)
                .build();
        transcodeService.sendTranscodeResult(dto, fileMd5);
    }
}

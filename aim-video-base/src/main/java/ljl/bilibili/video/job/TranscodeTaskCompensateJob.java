package ljl.bilibili.video.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.movicommonmq.constant.MqConstant;
import ljl.bilibili.movicommonmq.model.dto.TranscodeMessage;
import ljl.bilibili.movicommonmq.service.MqSender;
import ljl.bilibili.video.entity.FileMetaEntity;
import ljl.bilibili.video.mapper.FileMetaMapper;
import ljl.bilibili.video.model.enums.FileMetaExistStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.List;

import static ljl.bilibili.video.constant.Constant.ASYNC_THRESH;

/**
 * 转码任务补偿定时任务
 * 定时轮询僵尸任务，确保至少一次投递
 */
@Slf4j
@Component
public class TranscodeTaskCompensateJob {

    @Resource
    private FileMetaMapper fileMetaMapper;
    @Resource
    private MqSender mqSender;

    // 补偿阈值：文件上传完成且转码状态为INIT超过30分钟才认为是僵尸任务
    private static final long THRESH = 30L;

    @XxlJob("transcodeTaskCompensateJob")
    public void compensateJob() {
        // 获取分片参数 (如果将来要做集群分片广播，这里预留好了)
        int shardIndex = XxlJobHelper.getShardIndex();
        int shardTotal = XxlJobHelper.getShardTotal();

        XxlJobHelper.log("开始执行僵尸任务补偿扫描...");

        // 1. 查询 (增加 LIMIT 和 id 倒序，防止 OOM)
        LambdaQueryWrapper<FileMetaEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(FileMetaEntity::getTranscodingStatus, TranscodeStatus.INIT)
                .eq(FileMetaEntity::getIsUploaded, FileMetaExistStatus.EXISTED)
                .le(FileMetaEntity::getUpdateTime, LocalDateTime.now().minusMinutes(THRESH))
                // 兜底策略通常只需要处理少量的异常数据，一次捞 100-500 条足够了
                .last("LIMIT 500");

        // 如果要支持分片，可以在这里加 .apply("MOD(id, " + shardTotal + ") = " + shardIndex)
        List<FileMetaEntity> fileMetaList = fileMetaMapper.selectList(wrapper);

        if (fileMetaList.isEmpty()) {
            XxlJobHelper.log("未发现僵尸任务，任务结束。");
            return;
        }

        XxlJobHelper.log("发现 {} 个僵尸任务，开始重新投递...", fileMetaList.size());

        // 2. 重新投递
        for (FileMetaEntity fileMeta : fileMetaList) {
            // 单个任务失败不要影响其他任务，加上 try-catch
            try {
                // 2.1 构造消息
                TranscodeMessage message = new TranscodeMessage();
                message.setObjectSource(fileMeta.getObjectKeySource());
                message.setFileMd5(fileMeta.getFileMd5());
                message.setFileSize(fileMeta.getFileSize());

                // 2.2 发送 MQ
                String tag = fileMeta.getFileSize() > ASYNC_THRESH ?
                        MqConstant.ROCKETMQ_TAG_TRANSCODE_ASYNC :
                        MqConstant.ROCKETMQ_TAG_TRANSCODE_SYNC;

                mqSender.sendReliable(
                        MqConstant.ROCKETMQ_TOPIC_TRANSCODE,
                        tag,
                        fileMeta.getFileMd5(),
                        MqConstant.MQ_PRODUCER_RETRY_KEY_TRANSCODE,
                        message);

                // 2.3 更新 updateTime
                // 推荐写法：创建一个新对象，只赋值 ID 和 updateTime
                FileMetaEntity updateEntity = FileMetaEntity.builder()
                        .id(fileMeta.getId())
                        .updateTime(LocalDateTime.now())
                        .build();
                fileMetaMapper.updateById(updateEntity);

                log.info("僵尸任务补偿发送成功: md5={}", fileMeta.getFileMd5());

            } catch (Exception e) {
                // 异常捕获，打印日志，继续循环处理下一个
                log.error("僵尸任务补偿发送失败: md5={}", fileMeta.getFileMd5(), e);
            }
        }
    }
}
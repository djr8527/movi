package ljl.bilibili.video.consumer;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.model.dto.TranscodeDTO;
import ljl.bilibili.movicommonmq.constant.MqConstant;
import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.movicommonmq.util.RocketMQContext;
import ljl.bilibili.video.entity.FileMetaEntity;
import ljl.bilibili.video.entity.VideoInfoEntity;
import ljl.bilibili.video.mapper.FileMetaMapper;
import ljl.bilibili.video.mapper.VideoInfoMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import javax.annotation.Resource;
import java.util.List;

@Component
@Slf4j
@RocketMQMessageListener(
        topic = MqConstant.ROCKETMQ_TOPIC_TRANSCODE_CALLBACK,
        selectorExpression = MqConstant.ROCKETMQ_TAG_TRANSCODE_CALLBACK,
        consumerGroup = MqConstant.ROCKETMQ_CONSUMER_GROUP_TRANSCODE_CALLBACK)
public class TranscodeCallbackConsumer extends MqConsumerTemplate<TranscodeDTO> {

    @Resource
    private VideoInfoMapper videoInfoMapper;
    @Resource
    private FileMetaMapper fileMetaMapper;

    private static final String TABLE_VIDEO = "VideoInfo";
    private static final String TABLE_META = "FileMeta";

    @Override
    public void execute(TranscodeDTO message) {
        String fileMd5 = message.getFileMd5();
        TranscodeStatus status = message.getStatus();

        // ---------------------------------------------------------
        // 1. 先更新物理文件表 (FileMeta) - 无论成功失败都要更新
        // ---------------------------------------------------------
        LambdaUpdateWrapper<FileMetaEntity> metaWrapper = new LambdaUpdateWrapper<FileMetaEntity>()
                .eq(FileMetaEntity::getFileMd5, fileMd5)
                .eq(FileMetaEntity::getTranscodingStatus, TranscodeStatus.PROCESSING) // 乐观锁 幂等更新
                .set(FileMetaEntity::getTranscodingStatus, status);

        if (TranscodeStatus.SUCCESS.equals(status)) {
            metaWrapper
                    .set(FileMetaEntity::getObjectKeyTarget, message.getObjectKeyTarget())
                    .set(FileMetaEntity::getObjectKeyCover, message.getObjectKeyCover());
        }

        int metaRows = fileMetaMapper.update(null, metaWrapper);
        logUpdateResult(TABLE_META, fileMd5, metaRows, status.getDesc());

        // ---------------------------------------------------------
        // 2. 再更新业务表 (VideoInfo) - 视情况更新
        // ---------------------------------------------------------
        Long count = videoInfoMapper.selectCount(new LambdaQueryWrapper<VideoInfoEntity>()
                .eq(VideoInfoEntity::getFileMd5, fileMd5));

        if(count==0){
            if(RocketMQContext.getRetryTimes()<3){
                throw new RuntimeException("暂未查到视频，可能事务未提交");
            }
            return;//超过3次丢弃消息，已完成meta转码状态记录，确保了转码与发布同时导致的并发问题
        }

        if (TranscodeStatus.SUCCESS.equals(status)) {
            // 批量修补封面 (仅针对没有封面的记录) ---
            videoInfoMapper.update(null, new LambdaUpdateWrapper<VideoInfoEntity>()
                    .eq(VideoInfoEntity::getFileMd5, fileMd5)
                    .eq(VideoInfoEntity::getStatus, TranscodeStatus.PROCESSING)
                    .and(w -> w.isNull(VideoInfoEntity::getObjectKeyCover).or().eq(VideoInfoEntity::getObjectKeyCover, ""))
                    .set(VideoInfoEntity::getObjectKeyCover, message.getObjectKeyCover())
            );

            // 批量更新 HLS 和 状态 (针对所有记录) ---
            // SQL: UPDATE video_info SET hls = '...', status = 'PUBLISHED' WHERE md5 = ? AND status = 'PROCESSING'
            int rows = videoInfoMapper.update(null, new LambdaUpdateWrapper<VideoInfoEntity>()
                    .eq(VideoInfoEntity::getFileMd5, fileMd5)
                    .eq(VideoInfoEntity::getStatus, TranscodeStatus.PROCESSING)
                    .set(VideoInfoEntity::getObjectKeyHls, message.getObjectKeyTarget())
                    .set(VideoInfoEntity::getStatus, status)
            );
            logUpdateResult(TABLE_VIDEO, fileMd5, rows, status.getDesc());

        } else {
            // --- 失败场景: 只需要一条 SQL 直接批量改状态 ---
            int rows = videoInfoMapper.update(null, new LambdaUpdateWrapper<VideoInfoEntity>()
                    .eq(VideoInfoEntity::getFileMd5, fileMd5)
                    .eq(VideoInfoEntity::getStatus, TranscodeStatus.PROCESSING)
                    .set(VideoInfoEntity::getStatus, status)
            );
            logUpdateResult(TABLE_VIDEO, fileMd5, rows, status.getDesc());
        }
    }

    private void logUpdateResult(String table, String fileMd5, int rows, String statusDesc) {
        if (rows > 0) {
            log.info("[{}] 表状态更新成功 ({}): {}", table, statusDesc, fileMd5);
        } else {
            log.info("[{}] 表更新跳过 (幂等或记录不存在): {}", table, fileMd5);
        }
    }

    @Override
    protected boolean needRedisDedup() {
        return false;
    }
}

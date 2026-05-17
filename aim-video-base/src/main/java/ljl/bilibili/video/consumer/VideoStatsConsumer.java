package ljl.bilibili.video.consumer;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import ljl.bilibili.model.dto.VideoStatDTO;
import ljl.bilibili.movicommonmq.constant.VideoMqConstant;
import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.video.entity.MirrorVideoStatsEntity;
import ljl.bilibili.video.mapper.MirrorVideoStatsMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * 视频统计冗余消费者
 * <p>
 * 消费 video-interact 发送的视频统计增量消息（topic-video-stats），
 * 将 play/like/comment/collect 增量累加到 t_mirror_video_stats 冗余表。
 * 若目标行不存在则先插入零值行再重试更新（兼容并发插入冲突）。
 * 更新失败时抛出异常触发 MQ 重试。
 * </p>
 */
@Component
@RocketMQMessageListener(
        consumerGroup = VideoMqConstant.ROCKETMQ_CONSUMER_GROUP_VIDEO_STATS,
        topic = VideoMqConstant.ROCKETMQ_TOPIC_VIDEO_STATS)
@Slf4j
public class VideoStatsConsumer extends MqConsumerTemplate<VideoStatDTO> {

    @Resource
    private MirrorVideoStatsMapper mirrorVideoStatsMapper;

    @Override
    protected void execute(VideoStatDTO message) {
        Long videoId = message.getVideoId();
        if (videoId == null) {
            log.error("接收到非法视频统计消息：videoId 为空");
            return;
        }

        // 全零增量跳过
        boolean hasUpdate = hasNonZeroDelta(message);
        if (!hasUpdate) {
            log.debug("视频统计增量全为0，跳过: videoId={}", videoId);
            return;
        }

        try {
            int rows = mirrorVideoStatsMapper.update(null, buildUpdateWrapper(message));
            if (rows == 0) {
                // 记录不存在，插入零值行后重试更新
                MirrorVideoStatsEntity entity = new MirrorVideoStatsEntity();
                entity.setVideoId(videoId);
                entity.setPlayCount(0L);
                entity.setLikeCount(0L);
                entity.setCommentCount(0L);
                entity.setCollectCount(0L);
                try {
                    mirrorVideoStatsMapper.insert(entity);
                } catch (Exception ignored) {
                    // 并发插入冲突，忽略
                }
                mirrorVideoStatsMapper.update(null, buildUpdateWrapper(message));
            }
            log.info("视频统计冗余同步成功: videoId={}", videoId);
        } catch (Exception e) {
            log.error("视频统计冗余更新异常: videoId={}", videoId, e);
            throw e;
        }
    }

    private boolean hasNonZeroDelta(VideoStatDTO dto) {
        return (dto.getPlayCount() != null && dto.getPlayCount() != 0)
                || (dto.getLikeCount() != null && dto.getLikeCount() != 0)
                || (dto.getCommentCount() != null && dto.getCommentCount() != 0)
                || (dto.getCollectCount() != null && dto.getCollectCount() != 0);
    }

    private LambdaUpdateWrapper<MirrorVideoStatsEntity> buildUpdateWrapper(VideoStatDTO message) {
        LambdaUpdateWrapper<MirrorVideoStatsEntity> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(MirrorVideoStatsEntity::getVideoId, message.getVideoId());

        if (message.getPlayCount() != null && message.getPlayCount() != 0)
            wrapper.setSql("play_count = GREATEST(0, play_count + " + message.getPlayCount() + ")");
        if (message.getLikeCount() != null && message.getLikeCount() != 0)
            wrapper.setSql("like_count = GREATEST(0, like_count + " + message.getLikeCount() + ")");
        if (message.getCommentCount() != null && message.getCommentCount() != 0)
            wrapper.setSql("comment_count = GREATEST(0, comment_count + " + message.getCommentCount() + ")");
        if (message.getCollectCount() != null && message.getCollectCount() != 0)
            wrapper.setSql("collect_count = GREATEST(0, collect_count + " + message.getCollectCount() + ")");

        return wrapper;
    }
}

package ljl.bilibili.userservice.consumer;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import ljl.bilibili.model.dto.UserStatDTO;
import ljl.bilibili.movicommonmq.constant.UserMqConstant;
import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.userservice.entity.UserStat;
import ljl.bilibili.userservice.mapper.UserStatMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Component
@RocketMQMessageListener(
        consumerGroup = UserMqConstant.ROCKETMQ_CONSUMER_GROUP_USER_STATS,
        topic = UserMqConstant.ROCKETMQ_TOPIC_USER_STATS)
@Slf4j
public class UserStatsConsumer extends MqConsumerTemplate<UserStatDTO> {

    @Resource
    private UserStatMapper userStatMapper;

    @Override
    protected void execute(UserStatDTO message) {
        Long userId = message.getUserId();

        if (userId == null) {
            log.error("接收到非法用户统计消息：userId 为空");
            return;
        }

        LambdaUpdateWrapper<UserStat> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(UserStat::getUserId, userId);

        boolean hasUpdate = false;

        if (message.getTotalPlayCount() != null && message.getTotalPlayCount() != 0) {
            wrapper.setSql("total_play_count = total_play_count + " + message.getTotalPlayCount());
            hasUpdate = true;
        }

        if (message.getTotalLikeCount() != null && message.getTotalLikeCount() != 0) {
            wrapper.setSql("total_like_count = total_like_count + " + message.getTotalLikeCount());
            hasUpdate = true;
        }

        if (message.getTotalFavCount() != null && message.getTotalFavCount() != 0) {
            wrapper.setSql("total_fav_count = total_fav_count + " + message.getTotalFavCount());
            hasUpdate = true;
        }

        // 所有增量都为 0，无需更新，直接返回
        if (!hasUpdate) {
            log.info("用户统计增量均为0，跳过更新: userId={}", userId);
            return;
        }

        try {
            int rows = userStatMapper.update(null, wrapper);
            if (rows > 0) {
                log.info("用户统计数据同步成功: userId={}", userId);
            } else {
                log.warn("用户统计数据同步完成，但未匹配到记录: userId={}", userId);
            }
        } catch (Exception e) {
            log.error("用户统计数据更新异常: userId={}, error={}", userId, e.getMessage());
            throw e;
        }
    }
}
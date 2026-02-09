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

        // 1. 健壮性检查：如果 userId 为空，直接跳过，防止 SQL 报错
        if (userId == null) {
            log.error("接收到非法用户统计消息：userId 为空");
            return;
        }

        // 2. 使用 LambdaUpdateWrapper 配合 setSql 实现原子累加

        LambdaUpdateWrapper<UserStat> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(UserStat::getUserId, userId);

        // 3. 只有当增量不为 0 时才拼接 SQL，减少数据库无效计算
        if (message.getTotalPlayCount() != null && message.getTotalPlayCount() != 0) {
            wrapper.setSql("total_play_count = total_play_count + " + message.getTotalPlayCount());
        }

        if (message.getTotalLikeCount() != null && message.getTotalLikeCount() != 0) {
            wrapper.setSql("total_like_count = total_like_count + " + message.getTotalLikeCount());
        }

        if (message.getTotalFavCount() != null && message.getTotalFavCount() != 0) {
            wrapper.setSql("total_fav_count = total_fav_count + " + message.getTotalFavCount());
        }

        // 4. 执行更新
        try {
            int rows = userStatMapper.update(null, wrapper);
            if (rows > 0) {
                log.info("用户统计数据同步成功: userId={}", userId);
            } else {
                log.warn("用户统计数据同步完成，但未匹配到记录: userId={}", userId);
            }
        } catch (Exception e) {
            log.error("用户统计数据更新异常: userId={}, error={}", userId, e.getMessage());
            // 抛出异常触发 MQ 重试
            throw e;
        }
    }
}
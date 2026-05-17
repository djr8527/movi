package ljl.bilibili.movivideointeract.job;

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xxl.job.core.handler.annotation.XxlJob;
import ljl.bilibili.model.dto.UserStatDTO;
import ljl.bilibili.model.dto.VideoStatDTO;
import ljl.bilibili.movicommonmq.constant.UserMqConstant;
import ljl.bilibili.movicommonmq.constant.VideoMqConstant;
import ljl.bilibili.movicommonmq.service.MqSender;
import ljl.bilibili.movicommonmq.util.MqKeyUtils;
import ljl.bilibili.movivideointeract.mapper.stats.CommentStatsMapper;
import ljl.bilibili.movivideointeract.mapper.stats.VideoStatsMapper;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import ljl.bilibili.movivideointeract.util.RedisKeyUtils;
import ljl.bilibili.util.LuaUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
@Slf4j
public class FlushStatsToDbJob {
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private VideoStatsMapper videoStatsMapper;
    @Resource
    private CommentStatsMapper commentStatsMapper;
    @Resource
    private DefaultRedisScript<Long> decrStatsScript;
    @Resource
    private LuaUtil luaUtil;

    @Resource
    private MqSender mqSender;

    /**
     * 通用计数定时任务
     */
    @XxlJob("flushStatsToDbJob")
    public void flushToDb() {
        // 1. 获取所有业务类型的脏数据 Key
        List<String> dirtyKeys = BizContentType.getDirtyKeys();

        for (String dirtyKey : dirtyKeys) {
            // 解析出当前的业务类型 (例如从 interaction:dirty:biz_video 中解析出 biz_video)
            String bizDesc = dirtyKey.substring(dirtyKey.lastIndexOf(":") + 1);
            BizContentType bizType = BizContentType.getTypeByDesc(bizDesc);

            if (bizType == null) continue;

            // 2. 获取该业务下所有发生变动的 ID
            Set<String> dirtyIds = stringRedisTemplate.opsForSet().members(dirtyKey);
            if (CollUtil.isEmpty(dirtyIds)) continue;

            log.info("开始同步业务 [{}] 的统计数据，共 {} 条", bizDesc, dirtyIds.size());

            for (String idStr : dirtyIds) {
                // N+1 问题
                syncSingleEntity(bizType, idStr, dirtyKey);
            }
        }
    }

    /**
     * 同步单个实体的所有操作计数
     */
    private void syncSingleEntity(BizContentType bizType, String bizId, String dirtyKey) {
        String incKey = RedisKeyUtils.getKeyStatsInc(bizType, Long.valueOf(bizId));
        // 1. 原子获取并删除增量（使用 Lua 确保不丢数，此处简化为 entries + delete）
        // 获取业务下所有操作的计数
        // 视频id-点赞数、播放数、评论数、弹幕数等等
        Map<Object, Object> statsMap = stringRedisTemplate.opsForHash().entries(incKey);
        if (statsMap.isEmpty()) {
            stringRedisTemplate.opsForSet().remove(dirtyKey, bizId);
            return;
        }

        // 2. 执行数据库累加
        try {
            try {
                boolean success = doUpdateDb(bizType, Long.parseLong(bizId), statsMap);
                if (success) {
                    // BIZ_VIDEO 更新成功后，同步增量到 video-base 冗余表
                    if (bizType == BizContentType.BIZ_VIDEO) {
                        if (!sendVideoStatsMq(bizId, statsMap)) {
                            return; // 发送失败，不移除 dirty 标记，下次 Job 重试
                        }
                    }
                    // 成功后扣减inc增量缓存中的值
                    List<String> args = new ArrayList<>();
                    statsMap.forEach((opDesc, val) -> {
                        args.add(opDesc.toString());
                        args.add(String.valueOf(val));
                    });
                    luaUtil.executeScriptList(decrStatsScript, Collections.singletonList(incKey), args);
                    // 成功后移除脏标记
                    stringRedisTemplate.opsForSet().remove(dirtyKey, bizId);
                }
            } catch (Exception e) {
                // 业务失败回滚db
                compensateDb(bizType, Long.parseLong(bizId), statsMap);
                log.error("同步业务 {} ID {} 失败", bizType.getDesc(), bizId, e);
            }
        } catch (Exception e) {
            // 这里捕获的是 doUpdateDb 本身的异常，此时 DB 事务自动回滚，不需要手动处理
            log.error("同步业务 {} ID {} DB阶段失败", bizType.getDesc(), bizId, e);
        }
    }

    private void compensateDb(BizContentType bizType, Long bizId, Map<Object, Object> statsMap) {
        // 1. 构造一个数值取反的 Map
        Map<Object, Object> reverseMap = new HashMap<>();
        statsMap.forEach((key, val) -> {
            reverseMap.put(key, - Long.parseLong(val.toString())); // 关键：正数变负数
        });

        // 2. 再次调用更新 DB 的方法
        try {
            doUpdateDb(bizType, bizId, reverseMap);
            log.warn("DB回滚补偿成功: bizId={}", bizId);
        } catch (Exception e) {
            // ☠️ 如果连补偿都失败了，说明数据库炸了或者网络断了
            // 这时候只能发钉钉/飞书报警，人工介入修数据了
            log.error("CRITICAL: DB回滚补偿失败！！！数据不一致，请紧急处理！bizId={}", bizId, e);
        }
    }

    /**
     * 根据业务类型路由到不同的更新逻辑
     */
    private boolean doUpdateDb(BizContentType bizType, Long bizId, Map<Object, Object> statsMap) {
        switch (bizType) {
            case BIZ_VIDEO:
                return updateLocalStats(videoStatsMapper, "video_id", bizId, statsMap);
            case BIZ_COMMENT:
                return updateLocalStats(commentStatsMapper, "id", bizId, statsMap);
            case BIZ_USER:
                return updateUserStats(bizId, statsMap);
            default:
                return false;
        }
    }

    // 针对本地更新的 SQL 优化
    private boolean updateLocalStats(BaseMapper mapper, String idColumn, Long id, Map<Object, Object> statsMap) {
        UpdateWrapper<Object> wrapper = new UpdateWrapper<>();
        wrapper.eq(idColumn, id);

        AtomicBoolean hasUpdate = new AtomicBoolean(false);
        statsMap.forEach((opDesc, val) -> {
            String column = getColumnName(opDesc.toString());
            long delta = Long.parseLong(val.toString());
            if (column != null && delta != 0) {
                // 使用 GREATEST 兜底，防止出现负数
                wrapper.setSql(column + " = GREATEST(0, " + column + " + " + delta + ")");
                hasUpdate.set(true);
            }
        });

        return !hasUpdate.get() || mapper.update(null, wrapper) > 0;
    }

    /**
     * 将视频维度的统计增量通过 MQ 同步到 video-base 的冗余表
     * <p>
     * 从 statsMap 中提取 play/like/comment/collect 四类增量，
     * 封装为 VideoStatDTO 发送到 topic-video-stats。
     * 全部增量为 0 时跳过发送；发送失败返回 false，
     * 外层不移除 dirty 标记，下次 Job 自动重试。
     * </p>
     */
    private boolean sendVideoStatsMq(String videoId, Map<Object, Object> statsMap) {
        VideoStatDTO dto = new VideoStatDTO();
        dto.setVideoId(Long.valueOf(videoId));

        statsMap.forEach((opDesc, val) -> {
            InteractOperationType type = InteractOperationType.getTypeByDesc((String) opDesc);
            if (type == null) return;
            Long cnt = Long.parseLong(val.toString());
            switch (type) {
                case OPERATION_PLAY:
                    dto.setPlayCount(cnt);
                    break;
                case OPERATION_LIKE:
                    dto.setLikeCount(cnt);
                    break;
                case OPERATION_COMMENT:
                    dto.setCommentCount(cnt);
                    break;
                case OPERATION_COLLECT:
                    dto.setCollectCount(cnt);
                    break;
                default:
                    break;
            }
        });

        // 全部为 0 则跳过发送
        if ((dto.getPlayCount() == null || dto.getPlayCount() == 0)
                && (dto.getLikeCount() == null || dto.getLikeCount() == 0)
                && (dto.getCommentCount() == null || dto.getCommentCount() == 0)
                && (dto.getCollectCount() == null || dto.getCollectCount() == 0)) {
            return true;
        }

        try {
            String key = MqKeyUtils.generateStatsKey(BizContentType.BIZ_VIDEO.getDesc(), Long.valueOf(videoId));
            mqSender.sendSync(
                    VideoMqConstant.ROCKETMQ_TOPIC_VIDEO_STATS,
                    VideoMqConstant.ROCKETMQ_TAG_VIDEO_STATS,
                    key,
                    dto
            );
            return true;
        } catch (Exception e) {
            log.error("视频统计消息发送失败, videoId: {}", videoId, e);
            return false;
        }
    }

    private boolean updateUserStats(Long userId, Map<Object, Object> statsMap) {
        UserStatDTO dto = new UserStatDTO();
        dto.setUserId(userId);

        statsMap.forEach((opDesc, val) -> {
            InteractOperationType type = InteractOperationType.getTypeByDesc((String) opDesc);
            Long cnt = Long.parseLong(val.toString()); // 建议转一下防止类型转换异常

            switch (type) {
                case OPERATION_LIKE:
                    dto.setTotalLikeCount(cnt);
                    break;
                case OPERATION_PLAY:
                    dto.setTotalPlayCount(cnt);
                    break;
                case OPERATION_COLLECT:
                    dto.setTotalFavCount(cnt);
                    break;
                default:
                    break;
            }
        });


        try {
            // 唯一key用于幂等防重
            String key = MqKeyUtils.generateStatsKey(BizContentType.BIZ_USER.getDesc(), userId);
            mqSender.sendSync(
                    UserMqConstant.ROCKETMQ_TOPIC_USER_STATS,
                    UserMqConstant.ROCKETMQ_TAG_USER_STATS,
                    key,
                    dto
            );
            return true;
        } catch (Exception e) {
            log.error("用户统计消息发送失败, userId: {}", userId, e);
            // 返回 false，让外层不执行 Redis 的 remove 操作，下次 Job 重试
            return false;
        }
    }

    /**
     * 将 InteractOperationType 的 desc 映射为 DB 字段名
     */
    private String getColumnName(String opDesc) {
        InteractOperationType type = InteractOperationType.getTypeByDesc(opDesc);
        if (type == null) return null;

        switch (type) {
            case OPERATION_LIKE:
                return "like_count";
            case OPERATION_COMMENT:
                return "comment_count";
            case OPERATION_COLLECT:
                return "collect_count";
            case OPERATION_PLAY:
                return "play_count";
            default:
                return null; // 弹幕被忽略
        }
    }
}

package ljl.bilibili.notice.job;

import cn.hutool.core.util.StrUtil;
import com.xxl.job.core.handler.annotation.XxlJob;
import ljl.bilibili.movicommonmq.model.enums.NoticeTypeEnum;
import ljl.bilibili.notice.entity.Notice;
import ljl.bilibili.notice.mapper.NoticeMapper;
import ljl.bilibili.notice.model.enums.NoticeReadStatusEnum;
import ljl.bilibili.notice.utils.RedisKeyUtils;
import ljl.bilibili.util.DateTimeUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 聚合窗口落库定时任务
 * 扫描 Redis 中到期的聚合窗口（点赞/收藏），合并写入 DB，更新未读计数
 */
@Component
@Slf4j
public class NoticeAggFlushJob {

    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private NoticeMapper noticeMapper;

    private static final long WINDOW_MILLIS = 5 * 60 * 1000L;

    @XxlJob("noticeAggFlushJob")
    public void execute() {
        log.info("[NoticeAggFlushJob] 开始扫描聚合窗口");
        long now = System.currentTimeMillis();
        int count = 0;

        try (Cursor<byte[]> cursor = stringRedisTemplate.execute((RedisConnection connection) ->
                connection.scan(ScanOptions.scanOptions()
                        .match("notice:agg:*").count(200).build()), true)) {
            while (cursor != null && cursor.hasNext()) {
                String aggKey = new String(cursor.next());
                // 跳过正在处理中的临时 key
                if (aggKey.contains(":flush:")) {
                    continue;
                }
                try {
                    count += processOneKey(aggKey, now);
                } catch (Exception e) {
                    log.error("[NoticeAggFlushJob] 处理聚合key失败: key={}", aggKey, e);
                }
            }
        }

        log.info("[NoticeAggFlushJob] 扫描完成, 落库 {} 条", count);
    }

    private int processOneKey(String aggKey, long now) {
        // 先检查窗口是否到期
        Object firstTimeObj = stringRedisTemplate.opsForHash().get(aggKey, "firstTime");
        if (firstTimeObj == null) {
            return 0;
        }

        long firstTime = Long.parseLong(firstTimeObj.toString());
        if (now - firstTime < WINDOW_MILLIS) {
            return 0;
        }

        // 原子 RENAME 到临时 key，新消息会写入全新的 agg key
        String tmpKey = aggKey + ":flush:" + now;
        try {
            stringRedisTemplate.rename(aggKey, tmpKey);
        } catch (Exception e) {
            // key 可能已被其他实例处理或过期，跳过
            log.debug("[NoticeAggFlushJob] rename失败，key可能已被处理: {}", aggKey);
            return 0;
        }

        // 从临时 key 读取数据
        Map<Object, Object> data = stringRedisTemplate.opsForHash().entries(tmpKey);
        if (data.isEmpty()) {
            stringRedisTemplate.delete(tmpKey);
            return 0;
        }

        // 解析 aggKey: notice:agg:{receiverId}:{type}:{targetId}
        String[] parts = aggKey.split(":");
        if (parts.length != 5) {
            log.warn("[NoticeAggFlushJob] aggKey格式异常: {}", aggKey);
            stringRedisTemplate.delete(tmpKey);
            return 0;
        }

        Long receiverId = Long.valueOf(parts[2]);
        Integer type = Integer.valueOf(parts[3]);
        Long targetId = Long.valueOf(parts[4]);

        String senderIds = (String) data.get("senderIds");
        String countStr = (String) data.get("count");
        int senderCount = StrUtil.isNotBlank(countStr) ? Integer.parseInt(countStr) : 1;
        String targetTypeStr = (String) data.get("targetType");
        Integer targetType = StrUtil.isNotBlank(targetTypeStr) ? Integer.parseInt(targetTypeStr) : 1;

        // 落库
        Notice notice = new Notice();
        notice.setType(type);
        notice.setSenderIds(senderIds);
        notice.setSenderCount(senderCount);
        notice.setReceiverId(receiverId);
        notice.setTargetId(targetId);
        notice.setTargetType(targetType);
        notice.setStatus(NoticeReadStatusEnum.UNREAD.getCode());
        notice.setCreateTime(DateTimeUtils.fromEpochMilli(firstTime));

        try {
            noticeMapper.insert(notice);
        } catch (Exception e) {
            // insert 失败，把数据写回原 key 防止丢失
            log.error("[NoticeAggFlushJob] DB落库失败，数据写回Redis: key={}", aggKey, e);
            try {
                // renameIfAbsent：如果 aggKey 已存在（Consumer 写入了新数据），不覆盖
                Boolean renamed = stringRedisTemplate.renameIfAbsent(tmpKey, aggKey);
                if (!Boolean.TRUE.equals(renamed)) {
                    // aggKey 已有新数据，用 merge 方式把旧数据的 count 加回去
                    stringRedisTemplate.opsForHash().increment(aggKey, "count", senderCount);
                    stringRedisTemplate.delete(tmpKey);
                }
            } catch (Exception ex) {
                // rename 回去也失败，用 hset 兜底
                log.error("[NoticeAggFlushJob] rename回写失败，hset兜底: key={}", aggKey, ex);
                for (Map.Entry<Object, Object> entry : data.entrySet()) {
                    stringRedisTemplate.opsForHash().putIfAbsent(aggKey, entry.getKey().toString(), entry.getValue().toString());
                }
                stringRedisTemplate.delete(tmpKey);
            }
            throw new RuntimeException("DB落库失败", e);
        }

        // 更新未读计数
        String unreadKey = RedisKeyUtils.get_key_unread_count(receiverId);
        String field = RedisKeyUtils.get_filed_unread_count(NoticeTypeEnum.getByCode(type));
        stringRedisTemplate.opsForHash().increment(unreadKey, field, senderCount);
        stringRedisTemplate.expire(unreadKey, 30, TimeUnit.DAYS);

        // 删除临时key
        stringRedisTemplate.delete(tmpKey);

        log.info("[NoticeAggFlushJob] 落库成功: receiverId={}, type={}, targetId={}, senderCount={}",
                receiverId, type, targetId, senderCount);
        return 1;
    }

}

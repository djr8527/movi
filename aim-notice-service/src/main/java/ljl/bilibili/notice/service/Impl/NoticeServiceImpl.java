package ljl.bilibili.notice.service.Impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import ljl.bilibili.movicommonmq.model.enums.NoticeTypeEnum;
import ljl.bilibili.notice.entity.Notice;
import ljl.bilibili.notice.mapper.NoticeMapper;
import ljl.bilibili.notice.model.enums.NoticeReadStatusEnum;
import ljl.bilibili.notice.model.response.NoticeListResponse;
import ljl.bilibili.notice.model.response.NoticeUnReadCountResponse;
import ljl.bilibili.notice.service.NoticeService;
import ljl.bilibili.notice.utils.RedisKeyUtils;
import ljl.bilibili.util.PageResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
@Slf4j
public class NoticeServiceImpl implements NoticeService {
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private NoticeMapper noticeMapper;

    @Override
    public NoticeUnReadCountResponse checkUnReadCount(Long userId) {
        try {
            return checkUnReadCountFromRedis(userId);
        } catch (Exception e) {
            // Redis 不可用，降级查 DB
            log.warn("[NoticeService] Redis不可用，降级查DB: userId={}", userId, e);
            return rebuildUnreadCountFromDB(userId);
        }
    }

    /**
     * 从 Redis 读取未读计数，key 不存在时从 DB 懒加载重建
     */
    private NoticeUnReadCountResponse checkUnReadCountFromRedis(Long userId) {
        String key = RedisKeyUtils.get_key_unread_count(userId);
        Map<Object, Object> unReadCountMap = stringRedisTemplate.opsForHash().entries(key);

        // Redis key 不存在，从 DB 重建
        if (unReadCountMap.isEmpty()) {
            return rebuildUnreadCountFromDB(userId);
        }

        NoticeUnReadCountResponse response = new NoticeUnReadCountResponse();
        int totalCount = 0;
        for (Map.Entry<Object, Object> entry : unReadCountMap.entrySet()) {
            NoticeTypeEnum type = NoticeTypeEnum.getByCode(Integer.valueOf(entry.getKey().toString()));
            if (type == null) {
                continue;
            }
            int count = Math.max(Integer.parseInt(entry.getValue().toString()), 0);
            totalCount += count;
            response.setByType(count, type);
        }
        response.setTotalCount(totalCount);
        return response;
    }

    /**
     * 从 DB 重建未读计数并写回 Redis
     */
    private NoticeUnReadCountResponse rebuildUnreadCountFromDB(Long userId) {
        List<Map<String, Object>> dbCounts = noticeMapper.countUnreadByType(userId);
        NoticeUnReadCountResponse response = new NoticeUnReadCountResponse();
        int totalCount = 0;

        String key = RedisKeyUtils.get_key_unread_count(userId);
        Map<String, String> redisMap = new HashMap<>();

        for (Map<String, Object> row : dbCounts) {
            Integer typeCode = ((Number) row.get("type")).intValue();
            int count = ((Number) row.get("cnt")).intValue();
            NoticeTypeEnum type = NoticeTypeEnum.getByCode(typeCode);
            if (type == null) {
                continue;
            }
            totalCount += count;
            response.setByType(count, type);
            redisMap.put(String.valueOf(typeCode), String.valueOf(count));
        }
        response.setTotalCount(totalCount);

        // 写回 Redis
        try {
            if (!redisMap.isEmpty()) {
                stringRedisTemplate.opsForHash().putAll(key, redisMap);
                stringRedisTemplate.expire(key, 30, TimeUnit.DAYS);
            }
        } catch (Exception e) {
            log.warn("[NoticeService] 重建未读计数写回Redis失败: userId={}", userId, e);
        }

        return response;
    }

    @Override
    public PageResult<NoticeListResponse> listByType(Long userId, Integer type, Integer page, Integer size) {
        Page<Notice> pageParam = new Page<>(page, size);
        LambdaQueryWrapper<Notice> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Notice::getReceiverId, userId)
                .eq(type != null, Notice::getType, type)
                .orderByDesc(Notice::getCreateTime);

        Page<Notice> result = noticeMapper.selectPage(pageParam, wrapper);

        List<NoticeListResponse> list = result.getRecords().stream().map(notice -> {
            NoticeListResponse resp = new NoticeListResponse();
            BeanUtil.copyProperties(notice, resp, "senderIds");
            if (StrUtil.isNotBlank(notice.getSenderIds())) {
                resp.setSenderIds(Arrays.stream(notice.getSenderIds().split(","))
                        .map(Long::valueOf)
                        .collect(Collectors.toList()));
            } else {
                resp.setSenderIds(Collections.emptyList());
            }
            return resp;
        }).collect(Collectors.toList());

        return PageResult.of(list, result.getTotal());
    }

    @Override
    public void readAll(Long userId, Integer type) {
        NoticeTypeEnum noticeType = NoticeTypeEnum.getByCode(type);
        if (noticeType == null) {
            return;
        }

        // 先读取当前未读计数
        String key = RedisKeyUtils.get_key_unread_count(userId);
        String field = RedisKeyUtils.get_filed_unread_count(noticeType);
        Object currentVal = stringRedisTemplate.opsForHash().get(key, field);
        long currentCount = currentVal != null ? Long.parseLong(currentVal.toString()) : 0;

        LambdaUpdateWrapper<Notice> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Notice::getReceiverId, userId)
                .eq(Notice::getType, type)
                .eq(Notice::getStatus, NoticeReadStatusEnum.UNREAD.getCode())
                .set(Notice::getStatus, NoticeReadStatusEnum.READ_ALREADY.getCode());
        noticeMapper.update(null, wrapper);

        // 用 increment 减去之前读到的值，避免覆盖并发新增的计数
        if (currentCount > 0) {
            stringRedisTemplate.opsForHash().increment(key, field, -currentCount);
        }
    }

    @Override
    public void readOne(Long userId, Long noticeId) {
        LambdaUpdateWrapper<Notice> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Notice::getId, noticeId)
                .eq(Notice::getReceiverId, userId)
                .eq(Notice::getStatus, NoticeReadStatusEnum.UNREAD.getCode())
                .set(Notice::getStatus, NoticeReadStatusEnum.READ_ALREADY.getCode());
        int rows = noticeMapper.update(null, wrapper);

        // 只有确实更新了才减未读数
        if (rows > 0) {
            Notice notice = noticeMapper.selectById(noticeId);
            if (notice != null) {
                String key = RedisKeyUtils.get_key_unread_count(userId);
                String field = RedisKeyUtils.get_filed_unread_count(NoticeTypeEnum.getByCode(notice.getType()));
                stringRedisTemplate.opsForHash().increment(key, field, -notice.getSenderCount());
            }
        }
    }
}

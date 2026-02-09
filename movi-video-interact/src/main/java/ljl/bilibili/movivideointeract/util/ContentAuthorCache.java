package ljl.bilibili.movivideointeract.util;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import ljl.bilibili.movivideointeract.entity.stats.CommentStats;
import ljl.bilibili.movivideointeract.entity.stats.VideoStats;
import ljl.bilibili.movivideointeract.mapper.stats.CommentStatsMapper;
import ljl.bilibili.movivideointeract.mapper.stats.VideoStatsMapper;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.concurrent.TimeUnit;

import static ljl.bilibili.movivideointeract.constant.InteractConstant.*;

@Component
@Slf4j
public class ContentAuthorCache {
    @Resource
    private VideoStatsMapper videoStatsMapper;
    @Resource
    private CommentStatsMapper commentStatsMapper;

    // 本地缓存
    private final Cache<String, Long> authorReadCache = Caffeine.newBuilder()
            .maximumSize(50_000)
            .expireAfter(new Expiry<String, Long>() {
                @Override
                public long expireAfterCreate(String key, Long value, long currentTime) {
                    // 如果存入的是 -1 (空值)，则 1 分钟后过期
                    if (NULL_AUTHOR_ID.equals(value)) {
                        return DURATION_NULL;
                    }
                    // 否则 (正常作者ID)，30 分钟后过期
                    return DURATION_NORMAL;
                }

                @Override
                public long expireAfterUpdate(String key, Long value, long currentTime, long currentDuration) {
                    // 更新时，重置时间
                    // todo 封禁时更新缓存，不需要做
                    return getDuration(value);
                }

                @Override
                public long expireAfterRead(String key, Long value, long currentTime, long currentDuration) {
                    // 读取时，保持原有过期时间
                    return currentDuration;
                }

                // 抽取通用逻辑：根据值决定活多久
                private long getDuration(Long value) {
                    if (NULL_AUTHOR_ID.equals(value)) {
                        return TimeUnit.MINUTES.toNanos(1); // 空值活 1 分钟
                    }
                    return TimeUnit.MINUTES.toNanos(30);    // 真值活 30 分钟
                }
            })
            .build();

    /**
     * 统一入口
     */
    public Long getAuthorId(BizContentType bizType, Long bizId) {
        if (bizType == null || bizId == null) return null;

        String cacheKey = bizType.getCode() + ":" + bizId;

        // 1. 查 L1: 本地内存 (Caffeine)
        Long authorId = authorReadCache.getIfPresent(cacheKey);
        if (authorId != null) {
            return (NULL_AUTHOR_ID.equals(authorId)) ? null : authorId;
        }

        // 2.查询本地表
        authorId = fetchOriginalSource(bizType, bizId);

        // 3. 结果处理
        if (authorId != null) {
            // 正常值 30分钟过期
            authorReadCache.put(cacheKey, authorId);
            return authorId;
        } else {
            // 空值处理1分钟过期
            authorReadCache.put(cacheKey, NULL_AUTHOR_ID);
            return null;
        }
    }

    /**
     * 根据业务类型查询db
     */
    private Long fetchOriginalSource(BizContentType bizType, Long bizId) {
        try {
            switch (bizType) {
                case BIZ_VIDEO:
                    // 视频数据在远端 -> 走 RPC
                    VideoStats videoData = videoStatsMapper.selectOne(new LambdaQueryWrapper<VideoStats>()
                            .eq(VideoStats::getVideoId, bizId)
                            .select(VideoStats::getAuthorId));
                    return videoData !=null ?videoData.getAuthorId():null;
                case BIZ_COMMENT:
                    CommentStats commentStats = commentStatsMapper.selectOne(new LambdaQueryWrapper<CommentStats>()
                            .eq(CommentStats::getId, bizId)
                            .select(CommentStats::getAuthorId));
                    return commentStats != null ? commentStats.getAuthorId() : null;
                default:
                    return null;
            }
        } catch (Exception e) {
            log.error("回源查询失败: type={}, id={}", bizType, bizId, e);
            return null;
        }
    }

    /**
     * 【测试专用】手动注入本地缓存
     * 用于绕过 RPC 和 DB，直接模拟 content -> author 的关系
     *
     * @param bizType 业务类型
     * @param bizId   业务ID
     * @param authorId 模拟的作者ID
     */
    public void putLocalCache(BizContentType bizType, Long bizId, Long authorId) {
        if (bizType == null || bizId == null || authorId == null) {
            return;
        }
        String cacheKey = bizType.getCode() + ":" + bizId;

        // 直接写入 Caffeine，之后的 getAuthorId 就会命中 L1 缓存直接返回
        authorReadCache.put(cacheKey, authorId);

        log.info(">>>> [Test] 手动注入作者缓存: type={}, id={}, authorId={}", bizType, bizId, authorId);
    }

    /**
     * 【测试专用】手动清除某条缓存
     * 用于模拟缓存失效，测试回源逻辑
     */
    public void invalidateLocalCache(BizContentType bizType, Long bizId) {
        if (bizType == null || bizId == null) return;
        String cacheKey = bizType.getCode() + ":" + bizId;
        authorReadCache.invalidate(cacheKey);
        log.info(">>>> [Test] 手动清除作者缓存: key={}", cacheKey);
    }
}


package ljl.bilibili.movivideointeract.util;


import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import ljl.bilibili.movivideointeract.client.VideoClient;
import ljl.bilibili.movivideointeract.model.dto.VideoInfo; // 假设这是你的DTO
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import javax.annotation.Resource;
import java.util.concurrent.TimeUnit;

@Component
@Slf4j
public class VideoInfoCache {

    @Resource
    private VideoClient videoClient;

    // 空对象标记 (防止缓存穿透)
    private static final VideoInfo NULL_VIDEO = new VideoInfo();

    // 本地缓存
    private final Cache<Long, VideoInfo> videoCache = Caffeine.newBuilder()
            // 1. 调整容量：VideoInfo 对象较大，建议调小一点，比如 5000-10000
            // 或者使用 maximumWeight 来限制总内存占用
            .maximumSize(5000)

            // 2. 过期策略：热点视频信息变化不频繁，给 10-30 分钟都可以
            // 使用 expireAfterWrite 简单策略即可，不需要像 AuthorCache 那么复杂
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .build();

    /**
     * 获取视频详情（带两级缓存思想：L1 Caffeine -> L2 RPC）
     */
    public VideoInfo getVideoInfo(Long videoId) {
        if (videoId == null) return null;

        // 1. 查 Caffeine
        VideoInfo info = videoCache.getIfPresent(videoId);
        if (info != null) {
            // 如果取出来的是空值标记，说明之前查过不存在
            return (info == NULL_VIDEO) ? null : info;
        }

        // 2. 回源查 RPC (这里会发生网络 IO)
        info = fetchFromRpc(videoId);

        // 3. 写入缓存
        if (info != null) {
            videoCache.put(videoId, info);
            return info;
        } else {
            // 查不到也缓存空对象，防止缓存穿透（频繁查不存在的ID打挂RPC）
            // 空对象给个短过期时间，或者利用 Caffeine 的 put
            videoCache.put(videoId, NULL_VIDEO);
            return null;
        }
    }

    private VideoInfo fetchFromRpc(Long videoId) {
        try {
            // 这里调用你的 VideoClient
            // 建议：RPC 接口最好支持批量查询，或者这里只查单条
            return videoClient.getVideoInfo(videoId);
        } catch (Exception e) {
            log.error("VideoInfo RPC 回源失败: videoId={}", videoId, e);
            return null;
        }
    }

    // 手动失效（比如监听到视频修改的 MQ 消息时调用）
    public void invalidate(Long videoId) {
        videoCache.invalidate(videoId);
    }
}

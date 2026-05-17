package ljl.bilibili.movivideointeract.manager;

import cn.hutool.core.bean.BeanUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.movivideointeract.entity.mirror.MirrorUserInfo;
import ljl.bilibili.movivideointeract.entity.mirror.MirrorVideoInfo;
import ljl.bilibili.movivideointeract.mapper.mirror.MirrorUserInfoMapper;
import ljl.bilibili.movivideointeract.mapper.mirror.MirrorVideoInfoMapper;
import ljl.bilibili.movivideointeract.model.dto.UserInfoDetail;
import ljl.bilibili.movivideointeract.model.dto.VideoInfoDetail;
import ljl.bilibili.movivideointeract.util.RedisKeyUtils;
import ljl.bilibili.util.IdUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.annotation.Resource;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 用户/视频基本信息(冗余)管理
 * 先查redis后查db
 * 未命中查完db写回redis
 */
@Component
@Slf4j
public class BasicInfoManager {
    @Resource
    private MirrorUserInfoMapper userInfoMapper;
    @Resource
    private MirrorVideoInfoMapper videoInfoMapper;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private ObjectMapper objectMapper;
    @Resource
    private MinioProperties minioProperties;
    @Resource(name = "rebuildCacheThreadPoolExecutor")
    private ThreadPoolTaskExecutor rebuildCacheExecutor;

    /**
     * 根据用户ID获取用户基础信息（昵称、头像、简介）
     * 先查 Redis 缓存，未命中则查镜像库并回填缓存
     *
     * @param id 用户ID
     * @return 用户信息，不存在或 id 为 null 时返回 null
     */
    public UserInfoDetail getUserInfo(Long id) {
        if (id == null) {
            return null;
        }
        Map<Long, UserInfoDetail> map = getUserInfoBatch(Collections.singletonList(id));
        return map.get(id);
    }

    /**
     * 根据视频ID获取视频基础信息（标题、封面、播放地址等）
     * 先查 Redis 缓存，未命中则查镜像库并回填缓存
     *
     * @param id 视频ID
     * @return 视频信息，不存在或 id 为 null 时返回 null
     */
    public VideoInfoDetail getVideoInfo(Long id) {
        if (id == null) {
            return null;
        }
        Map<Long, VideoInfoDetail> map = getVideoInfoBatch(Collections.singletonList(id));
        return map.get(id);
    }

    /**
     * 批量获取用户基础信息（昵称、头像、简介）
     * 先查 Redis 缓存，未命中的 ID 从镜像库查询并异步回填缓存，存在穿透保护
     *
     * @param userIds 用户ID列表
     * @return userId -> UserInfoDetail 映射，不存在或 null/空列表时返回空 Map
     */
    public Map<Long, UserInfoDetail> getUserInfoBatch(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return new HashMap<>();
        }

        Map<Long, UserInfoDetail> resultMap = new HashMap<>();

        // 1.查询redis缓存的用户基础信息
        List<String> keys = userIds.stream().map(RedisKeyUtils::getKeyUserInfo).collect(Collectors.toList());
        List<String> cachedValues = stringRedisTemplate.opsForValue().multiGet(keys);
        // 保护性判断：防止 redis 宕机或网络问题导致 multiGet 返回 null
        if (cachedValues == null) {
            cachedValues = Collections.nCopies(userIds.size(), null);
        }

        // 2. 解析查询结果
        List<Long> missingIds = new ArrayList<>();
        for (int i = 0; i < userIds.size(); i++) {
            Long userId = userIds.get(i);
            boolean cacheHit = false;

            String json = cachedValues.get(i);
            if (StringUtils.hasText(json)) {
                if ("null".equals(json)) {
                    continue;
                }

                try {
                    UserInfoDetail userInfo = objectMapper.readValue(json, UserInfoDetail.class);
                    if (userInfo != null && userInfo.getNickName() != null) {
                        userInfo = processAvatar(userInfo);
                        if (userInfo.getUid() == null) {
                            userInfo.setUid(IdUtil.encode(userId));
                            userInfo.setUserId(userId);
                        }
                        resultMap.put(userId, userInfo);
                    }
                    cacheHit = true;
                } catch (IOException e) {
                    log.warn("反序列化用户缓存失败, userId: {}", userId, e);
                }
            }

            if (!cacheHit) {
                missingIds.add(userId);
            }
        }

        // 3. 未命中，查询镜像冗余库，并回填缓存
        if (!missingIds.isEmpty()) {
            List<MirrorUserInfo> dbResults = userInfoMapper.selectBatchIds(missingIds);
            Map<Long, UserInfoDetail> missingUserInfos = (dbResults == null || dbResults.isEmpty())
                    ? new HashMap<>()
                    : dbResults.stream().collect(Collectors.toMap(
                    MirrorUserInfo::getUserId,
                    info -> BeanUtil.copyProperties(info, UserInfoDetail.class),
                    (o1, o2) -> o1));

            // 回填缓存（回填）
            CompletableFuture.runAsync(() -> {
                stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
                    @Override
                    public Object execute(RedisOperations operations) throws DataAccessException {
                        for (Long userId : missingIds) {
                            UserInfoDetail userInfo = missingUserInfos.get(userId);
                            String key = RedisKeyUtils.getKeyUserInfo(userId);
                            if (userInfo == null) {//避免缓存穿透，设置短过期
                                operations.opsForValue().set(key, "null", RedisKeyUtils.getExpireTimeUserInfoShortTime(), TimeUnit.SECONDS);
                                continue;
                            }

                            try {
                                String json = objectMapper.writeValueAsString(userInfo);
                                operations.opsForValue().set(key, json, RedisKeyUtils.getExpireTimeUserInfo(), TimeUnit.SECONDS);
                            } catch (JsonProcessingException e) {
                                log.warn("序列化用户信息失败, userId: {}", userId, e);
                            }
                        }
                        return null;
                    }
                });
            }, rebuildCacheExecutor);

            // 填充返回结果
            for (UserInfoDetail dbInfo : missingUserInfos.values()) {
                resultMap.put(dbInfo.getUserId(), processAvatar(dbInfo));
            }
        }
        return resultMap;
    }



    /**
     * 批量获取视频基础信息（标题、封面、播放地址等）
     * 先查 Redis 缓存，未命中的 ID 从镜像库查询并异步回填缓存，存在穿透保护
     *
     * @param videoIds 视频ID列表
     * @return videoId -> VideoInfoDetail 映射，不存在或 null/空列表时返回空 Map
     */
    public Map<Long, VideoInfoDetail> getVideoInfoBatch(List<Long> videoIds) {
        if (videoIds == null || videoIds.isEmpty()) {
            return new HashMap<>();
        }

        Map<Long, VideoInfoDetail> resultMap = new HashMap<>();

        // 1. 批量查 Redis
        List<String> keys = videoIds.stream()
                .map(RedisKeyUtils::getKeyVideoInfo)
                .collect(Collectors.toList());
        List<String> cachedValues = stringRedisTemplate.opsForValue().multiGet(keys);
        if (cachedValues == null) {
            cachedValues = Collections.nCopies(videoIds.size(), null);
        }

        List<Long> missingIds = new ArrayList<>();
        for (int i = 0; i < videoIds.size(); i++) {
            Long videoId = videoIds.get(i);
            boolean cacheHit = false;

            String json = cachedValues.get(i);
            if (StringUtils.hasText(json)) {
                if ("null".equals(json)) {
                    // 穿透保护占位，直接跳过
                    continue;
                }

                try {
                    VideoInfoDetail videoInfo = objectMapper.readValue(json, VideoInfoDetail.class);
                    if (videoInfo != null && videoInfo.getTitle() != null) {
                        resultMap.put(videoId, processVideoInfo(videoInfo));
                    }
                    cacheHit = true;
                } catch (IOException e) {
                    log.warn("反序列化视频缓存失败, videoId: {}", videoId, e);
                }
            }

            if (!cacheHit) {
                missingIds.add(videoId);
            }
        }

        // 2. 未命中部分查 DB + 回填缓存
        if (!missingIds.isEmpty()) {
            List<MirrorVideoInfo> dbResults = videoInfoMapper.selectBatchIds(missingIds);
            Map<Long, VideoInfoDetail> missingVideoInfos = (dbResults == null || dbResults.isEmpty())
                    ? new HashMap<Long, VideoInfoDetail>()
                    : dbResults.stream().collect(Collectors.toMap(
                    MirrorVideoInfo::getVideoId,
                    info -> BeanUtil.copyProperties(info, VideoInfoDetail.class),
                    (o1, o2) -> o1
            ));

            // 异步回填缓存
            CompletableFuture.runAsync(() -> {
                stringRedisTemplate.executePipelined(new SessionCallback<Object>() {
                    @Override
                    public Object execute(RedisOperations operations) throws DataAccessException {
                        for (Long videoId : missingIds) {
                            VideoInfoDetail videoInfo = missingVideoInfos.get(videoId);
                            String key = RedisKeyUtils.getKeyVideoInfo(videoId);
                            if (videoInfo == null) {
                                // 避免缓存穿透
                                operations.opsForValue().set(
                                        key,
                                        "null",
                                        RedisKeyUtils.getExpireTimeUserInfoShortTime(), // 如果需要，也可以单独做一个短 TTL 的视频方法
                                        TimeUnit.SECONDS
                                );
                                continue;
                            }

                            try {
                                String json = objectMapper.writeValueAsString(videoInfo);
                                operations.opsForValue().set(
                                        key,
                                        json,
                                        RedisKeyUtils.getExpireTimeVideoInfo(),
                                        TimeUnit.SECONDS
                                );
                            } catch (JsonProcessingException e) {
                                log.warn("序列化视频信息失败, videoId: {}", videoId, e);
                            }
                        }
                        return null;
                    }
                });
            }, rebuildCacheExecutor);

            // 组装返回结果
            for (VideoInfoDetail dbInfo : missingVideoInfos.values()) {
                resultMap.put(dbInfo.getVideoId(), processVideoInfo(dbInfo));
            }
        }

        return resultMap;
    }

    /**
     * 通用 URL 处理：相对路径拼接 MinIO 端点，空值转空串
     * 用于头像、封面、视频地址等字段
     */
    private String processUrl(String url, String bucket) {
        if (!StringUtils.hasText(url)) {
            return "";
        }
        if (url.startsWith("http")) {
            return url;
        }
        return minioProperties.getEndpoint() + "/" + bucket + "/" + url;
    }

    /**
     * 处理用户头像 URL
     */
    private UserInfoDetail processAvatar(UserInfoDetail userInfoDetail) {
        if (userInfoDetail == null) {
            return null;
        }
        UserInfoDetail userInfo = BeanUtil.copyProperties(userInfoDetail, UserInfoDetail.class);
        userInfo.setAvatar(processUrl(userInfo.getAvatar(), minioProperties.getBucket().getAvatar()));
        if (userInfo.getUid() == null && userInfo.getUserId() != null) {
            userInfo.setUid(IdUtil.encode(userInfo.getUserId()));
        }
        if (userInfo.getUserId() == null && userInfo.getUid() != null) {
            userInfo.setUserId(IdUtil.decode(userInfo.getUid()));
        }
        return userInfo;
    }

    /**
     * 处理视频封面、视频地址等 URL
     */
    private VideoInfoDetail processVideoInfo(VideoInfoDetail videoInfoDetail) {
        if (videoInfoDetail == null) {
            return null;
        }
        VideoInfoDetail videoInfo = BeanUtil.copyProperties(videoInfoDetail, VideoInfoDetail.class);
        videoInfo.setCoverUrl(processUrl(videoInfo.getCoverUrl(), minioProperties.getBucket().getCover()));
        videoInfo.setVideoUrl(processUrl(videoInfo.getVideoUrl(), minioProperties.getBucket().getVideoHls()));
        return videoInfo;
    }

    // 开启L1本地缓存
    // todo 预留热点探测
    private boolean isNeedL1Cache() {
        return false;
    }
}



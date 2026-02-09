package ljl.bilibili.movivideointeract.service.videopage.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import ljl.bilibili.enums.BusinessCode;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.movivideointeract.client.UserClient;
import ljl.bilibili.movivideointeract.entity.collect.UserVideoFavorite;
import ljl.bilibili.movivideointeract.entity.stats.VideoStats;
import ljl.bilibili.movivideointeract.mapper.collect.UserVideoFavoriteMapper;
import ljl.bilibili.movivideointeract.mapper.stats.VideoStatsMapper;
import ljl.bilibili.movivideointeract.model.RedisData;
import ljl.bilibili.movivideointeract.model.dto.UserInfo;
import ljl.bilibili.movivideointeract.model.dto.VideoInfo;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import ljl.bilibili.movivideointeract.model.response.videopage.AuthorInfoResponse;
import ljl.bilibili.movivideointeract.model.response.videopage.RecommendVideoResponse;
import ljl.bilibili.movivideointeract.model.response.videopage.VideoDetailResponse;
import ljl.bilibili.movivideointeract.service.like.LikeService;
import ljl.bilibili.movivideointeract.service.videopage.VideoPageService;
import ljl.bilibili.movivideointeract.util.RedisKeyUtils;
import ljl.bilibili.movivideointeract.util.VideoInfoCache;
import ljl.bilibili.util.PageResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
public class VideoPageServiceImpl implements VideoPageService {

    @Resource
    private VideoInfoCache videoInfoCache;
    @Resource
    private VideoStatsMapper videoStatsMapper;
    @Resource
    private LikeService likeService;
    @Resource
    private UserVideoFavoriteMapper userVideoFavoriteMapper;
    @Resource
    private UserClient userClient;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private ObjectMapper objectMapper;

    @Override
    public VideoDetailResponse getVideoDetail(Long userId, Long videoId) {
        // 1. 获取视频基本信息
        VideoInfo videoInfo = videoInfoCache.getVideoInfo(videoId);
        if (videoInfo == null) {
            throw new BusinessException(BusinessCode.VIDEO_NOT_FOUND, "视频不存在");
        }

        VideoDetailResponse response = new VideoDetailResponse();
        response.setVideoId(videoInfo.getVideoId());
        response.setName(videoInfo.getVideoTitle());
        response.setIntro(videoInfo.getIntro());
        response.setVideoUrl(videoInfo.getVideoUrl());
        response.setCoverUrl(videoInfo.getVideoCover());
        response.setLength(videoInfo.getLength());
        response.setCreateTime(videoInfo.getCreateTime());

        // 2. 获取统计数据（先查 Redis，未命中查 DB）
        fillStatsFromRedisOrDb(response, videoId);

        // 3. 获取用户交互状态
        if (userId != null) {
            // 点赞状态
            response.setIsLiked(likeService.getLikeStatus(userId, videoId, BizContentType.BIZ_VIDEO));
            // 收藏状态
            response.setIsCollected(checkCollectStatus(userId, videoId));
        } else {
            response.setIsLiked(false);
            response.setIsCollected(false);
        }

        // 4. 获取作者信息
        Long authorId = videoInfo.getAuthorId();
        if (authorId != null) {
            AuthorInfoResponse authorInfo = new AuthorInfoResponse();
            authorInfo.setAuthorId(authorId);
            try {
                Map<Long, UserInfo> userInfoMap = userClient.getUserInfoBatch(Collections.singletonList(authorId));
                if (userInfoMap != null && userInfoMap.containsKey(authorId)) {
                    UserInfo userInfo = userInfoMap.get(authorId);
                    authorInfo.setNickName(userInfo.getNickName());
                    authorInfo.setAvatar(userInfo.getAvatar());
                }
            } catch (Exception e) {
                log.error("获取作者信息失败, authorId={}", authorId, e);
            }
            response.setAuthorInfo(authorInfo);
        }

        return response;
    }

    @Override
    public PageResult<RecommendVideoResponse> getRecommendVideos(Long videoId, Integer pageNum, Integer pageSize) {
        // 1. 从 t_stats_video 表查询，排除当前 videoId，按加权分数排序
        Page<VideoStats> page = new Page<>(pageNum, pageSize);
        QueryWrapper<VideoStats> queryWrapper = new QueryWrapper<>();
        queryWrapper.ne("video_id", videoId)
                .orderByDesc("play_count * 1 + like_count * 3 + collect_count * 5 + comment_count * 2");
        Page<VideoStats> statsPage = videoStatsMapper.selectPage(page, queryWrapper);

        if (statsPage.getRecords().isEmpty()) {
            return PageResult.empty();
        }

        List<VideoStats> statsList = statsPage.getRecords();

        // 2. 批量获取视频基本信息
        Map<Long, VideoInfo> videoInfoMap = new HashMap<>();
        for (VideoStats stats : statsList) {
            VideoInfo info = videoInfoCache.getVideoInfo(stats.getVideoId());
            if (info != null) {
                videoInfoMap.put(stats.getVideoId(), info);
            }
        }

        // 3. 收集所有作者 ID，批量获取作者信息
        Set<Long> authorIds = new HashSet<>();
        for (VideoStats stats : statsList) {
            if (stats.getAuthorId() != null) {
                authorIds.add(stats.getAuthorId());
            }
        }
        // 也从 videoInfo 中补充 authorId
        for (VideoInfo info : videoInfoMap.values()) {
            if (info.getAuthorId() != null) {
                authorIds.add(info.getAuthorId());
            }
        }

        Map<Long, UserInfo> userInfoMap = Collections.emptyMap();
        if (!authorIds.isEmpty()) {
            try {
                userInfoMap = userClient.getUserInfoBatch(new ArrayList<>(authorIds));
                if (userInfoMap == null) {
                    userInfoMap = Collections.emptyMap();
                }
            } catch (Exception e) {
                log.error("批量获取作者信息失败", e);
            }
        }

        // 4. 组装响应
        List<RecommendVideoResponse> resultList = new ArrayList<>();
        for (VideoStats stats : statsList) {
            RecommendVideoResponse item = new RecommendVideoResponse();
            item.setVideoId(stats.getVideoId());
            item.setPlayCount(stats.getPlayCount());
            item.setDanmakuCount(stats.getDanmakuCount());

            Long authorId = stats.getAuthorId();
            item.setAuthorId(authorId);

            VideoInfo info = videoInfoMap.get(stats.getVideoId());
            if (info != null) {
                item.setName(info.getVideoTitle());
                item.setCoverUrl(info.getVideoCover());
                item.setLength(info.getLength());
                item.setCreateTime(info.getCreateTime());
                if (authorId == null) {
                    authorId = info.getAuthorId();
                    item.setAuthorId(authorId);
                }
            }

            if (authorId != null && userInfoMap.containsKey(authorId)) {
                item.setAuthorName(userInfoMap.get(authorId).getNickName());
            }

            resultList.add(item);
        }

        return PageResult.of(resultList, statsPage.getTotal());
    }

    private void fillStatsFromRedisOrDb(VideoDetailResponse response, Long videoId) {
        String viewKey = RedisKeyUtils.getKeyStatsView(BizContentType.BIZ_VIDEO, videoId);

        // 尝试从 Redis 读取各项统计
        Long playCount = readStatFromRedis(viewKey, InteractOperationType.OPERATION_PLAY);
        Long likeCount = readStatFromRedis(viewKey, InteractOperationType.OPERATION_LIKE);
        Long collectCount = readStatFromRedis(viewKey, InteractOperationType.OPERATION_COLLECT);
        Long commentCount = readStatFromRedis(viewKey, InteractOperationType.OPERATION_COMMENT);

        // 如果 Redis 全部未命中，回源查 DB
        if (playCount == null && likeCount == null && collectCount == null && commentCount == null) {
            VideoStats stats = videoStatsMapper.selectOne(
                    new LambdaQueryWrapper<VideoStats>().eq(VideoStats::getVideoId, videoId));
            if (stats != null) {
                response.setPlayCount(stats.getPlayCount() != null ? stats.getPlayCount() : 0L);
                response.setLikeCount(stats.getLikeCount() != null ? stats.getLikeCount() : 0L);
                response.setCollectCount(stats.getCollectCount() != null ? stats.getCollectCount() : 0L);
                response.setDanmakuCount(stats.getDanmakuCount() != null ? stats.getDanmakuCount() : 0L);
                response.setCommentCount(stats.getCommentCount() != null ? stats.getCommentCount() : 0L);
                return;
            }
        }

        response.setPlayCount(playCount != null ? playCount : 0L);
        response.setLikeCount(likeCount != null ? likeCount : 0L);
        response.setCollectCount(collectCount != null ? collectCount : 0L);
        response.setCommentCount(commentCount != null ? commentCount : 0L);

        // 弹幕数单独处理（Redis 中没有 danmaku 操作类型，直接查 DB）
        VideoStats stats = videoStatsMapper.selectOne(
                new LambdaQueryWrapper<VideoStats>()
                        .eq(VideoStats::getVideoId, videoId)
                        .select(VideoStats::getDanmakuCount));
        response.setDanmakuCount(stats != null && stats.getDanmakuCount() != null ? stats.getDanmakuCount() : 0L);
    }

    private Long readStatFromRedis(String viewKey, InteractOperationType opType) {
        try {
            String field = RedisKeyUtils.getFieldStats(opType);
            Object jsonObj = stringRedisTemplate.opsForHash().get(viewKey, field);
            if (jsonObj == null) {
                return null;
            }
            String jsonStr = (String) jsonObj;
            RedisData<Long> redisData = objectMapper.readValue(jsonStr, new TypeReference<RedisData<Long>>() {});
            return redisData.getData();
        } catch (Exception e) {
            log.warn("从 Redis 读取统计数据失败, viewKey={}, opType={}", viewKey, opType, e);
            return null;
        }
    }

    private boolean checkCollectStatus(Long userId, Long videoId) {
        Long count = userVideoFavoriteMapper.selectCount(
                new LambdaQueryWrapper<UserVideoFavorite>()
                        .eq(UserVideoFavorite::getUserId, userId)
                        .eq(UserVideoFavorite::getVideoId, videoId));
        return count != null && count > 0;
    }
}

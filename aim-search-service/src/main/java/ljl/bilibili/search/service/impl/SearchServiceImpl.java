package ljl.bilibili.search.service.impl;

import ljl.bilibili.api.client.usercenter.UserFeignApi;
import ljl.bilibili.api.model.PrivilegeDTO;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.search.doc.UserDoc;
import ljl.bilibili.search.doc.VideoDoc;
import ljl.bilibili.search.mapper.FollowReadMapper;
import ljl.bilibili.search.model.enums.TimeRange;
import ljl.bilibili.search.model.enums.UserSortType;
import ljl.bilibili.search.model.enums.VideoSortType;
import ljl.bilibili.search.model.request.UserSearchRequest;
import ljl.bilibili.search.model.request.VideoSearchRequest;
import ljl.bilibili.search.model.response.UserSearchVO;
import ljl.bilibili.search.model.response.VideoSearchVO;
import ljl.bilibili.search.repository.SuggestionEsRepository;
import ljl.bilibili.search.repository.UserEsRepository;
import ljl.bilibili.search.repository.VideoEsRepository;
import ljl.bilibili.search.repository.VideoStatsRedisRepository;
import ljl.bilibili.search.service.SearchService;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.elasticsearch.search.sort.SortOrder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
public class SearchServiceImpl implements SearchService {

    @Resource
    private VideoEsRepository videoEsRepository;

    @Resource
    private UserEsRepository userEsRepository;

    @Resource
    private VideoStatsRedisRepository videoStatsRedisRepository;

    @Resource
    private SuggestionEsRepository suggestionEsRepository;

    @Resource
    private FollowReadMapper followReadMapper;

    @Resource
    private UserFeignApi userFeignApi;

    @Resource
    private MinioProperties minioProperties;

    // ==================== 视频搜索 ====================

    @Override
    public PageResult<VideoSearchVO> searchVideo(VideoSearchRequest request, Long authorId) {
        String keyword = request.getKeyword();

        boolean hasKeyword = keyword != null && !keyword.trim().isEmpty();
        boolean hasAuthorId = authorId != null;

        if (!hasKeyword && !hasAuthorId) {
            return PageResult.empty();
        }

        // 按作者浏览模式：隐私校验
        if (hasAuthorId) {
            Long currentUserId = UserContext.getUserId();
            boolean isSelf = authorId.equals(currentUserId);
            if (!isSelf) {
                try {
                    Result<PrivilegeDTO> privilegeResult = userFeignApi.getPrivilegeByUserId(authorId);
                    if (privilegeResult != null && privilegeResult.getData() != null) {
                        Integer videoSubmission = privilegeResult.getData().getVideoSubmission();
                        if (videoSubmission != null && videoSubmission == 0) {
                            return PageResult.empty();
                        }
                    }
                } catch (Exception e) {
                    log.warn("查询用户隐私设置失败，默认放行: authorId={}", authorId, e);
                }
            }
        }

        // 解析排序（按作者浏览且无关键词时默认按最新排序）
        VideoSortType sortType = parseSortType(request.getSortType());
        if (hasAuthorId && !hasKeyword && request.getSortType() == null) {
            sortType = VideoSortType.NEWEST;
        }
        String sortField = sortType.getField();
        SortOrder sortOrder = sortType == VideoSortType.NEWEST ? SortOrder.DESC : SortOrder.DESC;

        // 解析时间范围
        Long startTimeMillis = parseTimeRange(request.getTimeRange());

        try {
            // 获取总数
            long total = videoEsRepository.countByKeyword(keyword, authorId, startTimeMillis);
            if (total == 0) {
                return PageResult.empty();
            }

            // 计算分页偏移
            int page = request.getPage() == null ? 1 : request.getPage();
            int size = request.getSize() == null ? 20 : request.getSize();
            int from = (page - 1) * size;

            // 查询当前页
            List<VideoDoc> docs = videoEsRepository.searchByKeyword(
                    keyword, authorId, sortField, sortOrder, startTimeMillis, from, size);
            if (docs.isEmpty()) {
                return PageResult.of(Collections.emptyList(), total);
            }

            // 批量获取统计数据
            List<Long> videoIds = docs.stream()
                    .map(VideoDoc::getVideoId)
                    .collect(Collectors.toList());
            Map<Long, Map<String, Integer>> statsMap = videoStatsRedisRepository.batchGetStats(videoIds);

            // 组装 VO
            List<VideoSearchVO> voList = docs.stream()
                    .map(doc -> buildVideoSearchVO(doc, statsMap.get(doc.getVideoId())))
                    .collect(Collectors.toList());

            return PageResult.of(voList, total);
        } catch (Exception e) {
            log.error("视频搜索失败: keyword={}, authorId={}", keyword, authorId, e);
            return PageResult.empty();
        }
    }

    // ==================== 用户搜索 ====================

    @Override
    public PageResult<UserSearchVO> searchUser(UserSearchRequest request, Long currentUserId) {
        String keyword = request.getKeyword();
        if (keyword == null || keyword.trim().isEmpty()) {
            return PageResult.empty();
        }

        // 解析排序
        UserSortType userSort = parseUserSortType(request.getSortType());
        String sortField = userSort.getField();
        SortOrder sortOrder = userSort == UserSortType.FANS_ASC ? SortOrder.ASC : SortOrder.DESC;

        int page = request.getPage() == null ? 1 : request.getPage();
        int size = request.getSize() == null ? 20 : request.getSize();
        int from = (page - 1) * size;

        try {
            // ES 搜索
            List<UserDoc> userDocs = userEsRepository.searchByKeyword(
                    keyword, sortField, sortOrder, from, size);
            if (userDocs.isEmpty()) {
                return PageResult.empty();
            }

            // 查询总数
            long total = userEsRepository.countByKeyword(keyword);

            // 查询关注状态
            Set<Long> followedIds = Collections.emptySet();
            if (currentUserId != null) {
                List<Long> idolIds = userDocs.stream()
                        .map(UserDoc::getId)
                        .collect(Collectors.toList());
                List<Long> followed = followReadMapper.findFollowedIdolIds(currentUserId, idolIds);
                followedIds = new HashSet<>(followed);
            }

            // 组装 VO
            Set<Long> finalFollowedIds = followedIds;
            List<UserSearchVO> voList = userDocs.stream()
                    .map(doc -> {
                        UserSearchVO vo = new UserSearchVO();
                        vo.setUid(IdUtil.encode(doc.getId()));
                        vo.setNickname(doc.getNickname());
                        vo.setIntro(doc.getIntro());
                        vo.setCover(processUrl(doc.getCover(), minioProperties.getBucket().getAvatar()));
                        vo.setFansCount(doc.getFansCount());
                        vo.setVideoCount(doc.getVideoCount());
                        vo.setFollowed(finalFollowedIds.contains(doc.getId()));
                        return vo;
                    })
                    .collect(Collectors.toList());

            return PageResult.of(voList, total);
        } catch (Exception e) {
            log.error("用户搜索失败: keyword={}", keyword, e);
            return PageResult.empty();
        }
    }

    // ==================== 搜索联想 ====================

    @Override
    public List<String> getSuggestion(String prefix) {
        if (prefix == null || prefix.trim().isEmpty()) {
            return Collections.emptyList();
        }
        try {
            return suggestionEsRepository.suggest(prefix, 10);
        } catch (Exception e) {
            log.error("搜索联想失败: prefix={}", prefix, e);
            return Collections.emptyList();
        }
    }

    @Override
    public void recordSearchHistory(String keyword) {
        if (keyword == null || keyword.trim().isEmpty()) {
            return;
        }
        try {
            suggestionEsRepository.upsert(keyword.trim(), 1);
        } catch (Exception e) {
            log.error("记录搜索历史失败: keyword={}", keyword, e);
        }
    }

    // ==================== 工具方法 ====================

    private VideoSearchVO buildVideoSearchVO(VideoDoc doc, Map<String, Integer> stats) {
        VideoSearchVO vo = new VideoSearchVO();
        vo.setVideoId(doc.getVideoId());
        vo.setTitle(doc.getTitle());
        vo.setDescription(doc.getDescription());
        vo.setCategory(doc.getCategory());
        vo.setAuthorUid(IdUtil.encode(doc.getAuthorId()));
        vo.setAuthorName(doc.getAuthorName());
        vo.setCoverUrl(processUrl(doc.getCoverUrl(), minioProperties.getBucket().getCover()));
        vo.setDuration(doc.getDuration());
        vo.setPublishTime(doc.getPublishTime());
        vo.setHotScore(doc.getHotScore());

        if (stats != null) {
            vo.setPlayCount(stats.getOrDefault("playCount", 0));
            vo.setLikeCount(stats.getOrDefault("likeCount", 0));
            vo.setCollectCount(stats.getOrDefault("collectCount", 0));
            vo.setCommentCount(stats.getOrDefault("commentCount", 0));
            vo.setDanmakuCount(stats.getOrDefault("danmakuCount", 0));
        } else {
            vo.setPlayCount(0);
            vo.setLikeCount(0);
            vo.setCollectCount(0);
            vo.setCommentCount(0);
            vo.setDanmakuCount(0);
        }

        return vo;
    }

    private VideoSortType parseSortType(String sortType) {
        if (sortType == null || sortType.isEmpty()) {
            return VideoSortType.HOTTEST;
        }
        try {
            return VideoSortType.valueOf(sortType.toUpperCase());
        } catch (IllegalArgumentException e) {
            return VideoSortType.HOTTEST;
        }
    }

    private UserSortType parseUserSortType(String sortType) {
        if (sortType == null || sortType.isEmpty()) {
            return UserSortType.RELEVANCE;
        }
        try {
            return UserSortType.valueOf(sortType.toUpperCase());
        } catch (IllegalArgumentException e) {
            return UserSortType.RELEVANCE;
        }
    }

    private Long parseTimeRange(String timeRange) {
        if (timeRange == null || timeRange.isEmpty()) {
            return null;
        }
        try {
            TimeRange range = TimeRange.valueOf(timeRange.toUpperCase());
            LocalDateTime startTime = range.getStartTime();
            if (startTime == null) {
                return null;
            }
            return startTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String processUrl(String url, String bucket) {
        if (!StringUtils.hasText(url)) {
            return "";
        }
        if (url.startsWith("http")) {
            return url;
        }
        return minioProperties.getEndpoint() + "/" + bucket + "/" + url;
    }
}

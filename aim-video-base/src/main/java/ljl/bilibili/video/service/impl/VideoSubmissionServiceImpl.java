package ljl.bilibili.video.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.video.entity.MirrorVideoStatsEntity;
import ljl.bilibili.video.entity.VideoInfoEntity;
import ljl.bilibili.video.mapper.MirrorVideoStatsMapper;
import ljl.bilibili.video.mapper.VideoInfoMapper;
import ljl.bilibili.video.model.request.QueryVideoSubmissionsRequest;
import ljl.bilibili.video.model.response.VideoSubmissionVO;
import ljl.bilibili.video.service.VideoSubmissionService;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class VideoSubmissionServiceImpl implements VideoSubmissionService {

    @Resource
    private VideoInfoMapper videoInfoMapper;
    @Resource
    private MirrorVideoStatsMapper mirrorVideoStatsMapper;
    @Resource
    private MinioProperties minioProperties;

    /**
     * 分页查询用户投稿列表
     * <p>
     * 1. 按 userId 分页查询 t_video_info，按 createTime 倒序
     * 2. 批量 IN 查询 t_mirror_video_stats 获取统计数据
     * 3. 组装 VO 返回，统计行不存在时默认填 0
     * </p>
     */
    @Override
    public PageResult<VideoSubmissionVO> queryVideoSubmissions(Long userId, QueryVideoSubmissionsRequest request) {
        Page<VideoInfoEntity> page = new Page<>(request.getPageNo(), request.getPageSize());
        LambdaQueryWrapper<VideoInfoEntity> wrapper = new LambdaQueryWrapper<VideoInfoEntity>()
                .eq(VideoInfoEntity::getUserId, userId)
                .orderByDesc(VideoInfoEntity::getCreateTime);

        Page<VideoInfoEntity> result = videoInfoMapper.selectPage(page, wrapper);
        if (result.getRecords().isEmpty()) {
            return PageResult.empty();
        }

        List<Long> videoIds = result.getRecords().stream()
                .map(VideoInfoEntity::getId)
                .collect(Collectors.toList());

        // 批量查询统计数据
        List<MirrorVideoStatsEntity> statsList = mirrorVideoStatsMapper.selectList(
                new LambdaQueryWrapper<MirrorVideoStatsEntity>()
                        .in(MirrorVideoStatsEntity::getVideoId, videoIds));
        Map<Long, MirrorVideoStatsEntity> statsMap = statsList.stream()
                .collect(Collectors.toMap(MirrorVideoStatsEntity::getVideoId, s -> s));

        List<VideoSubmissionVO> voList = result.getRecords().stream().map(v -> {
            VideoSubmissionVO vo = new VideoSubmissionVO();
            vo.setVideoId(v.getId());
            vo.setTitle(v.getTitle());
            vo.setCoverUrl(buildFullUrl(minioProperties.getBucket().getCover(), v.getCoverUrl()));
            vo.setCategory(v.getCategory());
            vo.setDuration(v.getDuration());
            vo.setTranscodeStatus(v.getTranscodeStatus());
            vo.setCreateTime(v.getCreateTime());

            MirrorVideoStatsEntity stats = statsMap.get(v.getId());
            if (stats != null) {
                vo.setPlayCount(stats.getPlayCount());
                vo.setLikeCount(stats.getLikeCount());
                vo.setCommentCount(stats.getCommentCount());
                vo.setCollectCount(stats.getCollectCount());
            } else {
                vo.setPlayCount(0L);
                vo.setLikeCount(0L);
                vo.setCommentCount(0L);
                vo.setCollectCount(0L);
            }
            return vo;
        }).collect(Collectors.toList());

        return PageResult.of(voList, result.getTotal());
    }

    /**
     * 拼接 MinIO 完整访问 URL: {endpoint}/{bucket}/{objectKey}
     */
    private String buildFullUrl(String bucket, String objectKey) {
        if (StrUtil.isBlank(objectKey)) {
            return null;
        }
        return minioProperties.getEndpoint() + "/" + bucket + "/" + objectKey;
    }
}

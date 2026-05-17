package ljl.bilibili.search.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.search.doc.VideoDoc;
import ljl.bilibili.search.entity.CarouselVideo;
import ljl.bilibili.search.mapper.CarouselVideoMapper;
import ljl.bilibili.search.model.request.AddCarouselRequest;
import ljl.bilibili.search.model.request.BatchStatusRequest;
import ljl.bilibili.search.model.request.UpdateSortRequest;
import ljl.bilibili.search.model.response.CarouselVideoVO;
import ljl.bilibili.search.repository.VideoEsRepository;
import ljl.bilibili.search.repository.VideoStatsRedisRepository;
import ljl.bilibili.search.service.CarouselService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 轮播视频服务实现
 */
@Service
@Slf4j
public class CarouselServiceImpl implements CarouselService {

    @Resource
    private CarouselVideoMapper carouselVideoMapper;

    @Resource
    private VideoEsRepository videoEsRepository;

    @Resource
    private VideoStatsRedisRepository videoStatsRedisRepository;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private MinioProperties minioProperties;

    private static final String CAROUSEL_CACHE_KEY = "carousel:list";
    private static final long CAROUSEL_CACHE_TTL = 300; // 5分钟

    @Override
    public List<CarouselVideoVO> getCarouselList() {
        // 1. 尝试从 Redis 获取缓存
        String cacheKey = CAROUSEL_CACHE_KEY;
        List<CarouselVideoVO> cached = getCachedCarouselList(cacheKey);
        if (cached != null) {
            return cached;
        }

        // 2. 查询数据库（只查启用状态）
        LocalDateTime now = LocalDateTime.now();
        List<CarouselVideo> carousels = carouselVideoMapper.selectList(
                new LambdaQueryWrapper<CarouselVideo>()
                        .eq(CarouselVideo::getStatus, 1)
                        .le(CarouselVideo::getStartTime, now)
                        .ge(CarouselVideo::getEndTime, now)
                        .orderByAsc(CarouselVideo::getSortOrder)
        );

        if (carousels.isEmpty()) {
            return Collections.emptyList();
        }

        // 3. 从 ES 批量查询视频信息
        List<Long> videoIds = carousels.stream()
                .map(CarouselVideo::getVideoId)
                .collect(Collectors.toList());

        List<VideoDoc> videoDocs;
        try {
            videoDocs = videoEsRepository.batchGet(videoIds);
        } catch (Exception e) {
            log.error("从 ES 批量查询视频失败", e);
            return Collections.emptyList();
        }

        Map<Long, VideoDoc> videoMap = videoDocs.stream()
                .collect(Collectors.toMap(VideoDoc::getVideoId, v -> v, (a, b) -> a));

        // 4. 从 Redis 批量查询统计数据
        Map<Long, Map<String, Integer>> statsMap = videoStatsRedisRepository.batchGetStats(videoIds);

        // 5. 组装响应
        List<CarouselVideoVO> result = carousels.stream()
                .map(carousel -> buildCarouselVO(carousel, videoMap.get(carousel.getVideoId()), statsMap.get(carousel.getVideoId())))
                .collect(Collectors.toList());

        // 6. 写入缓存
        cacheCarouselList(cacheKey, result);

        return result;
    }

    @Override
    public List<CarouselVideoVO> getAllCarouselList() {
        // 管理员查询，不走缓存
        List<CarouselVideo> carousels = carouselVideoMapper.selectList(
                new LambdaQueryWrapper<CarouselVideo>()
                        .orderByAsc(CarouselVideo::getSortOrder)
        );

        if (carousels.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> videoIds = carousels.stream()
                .map(CarouselVideo::getVideoId)
                .collect(Collectors.toList());

        List<VideoDoc> videoDocs;
        try {
            videoDocs = videoEsRepository.batchGet(videoIds);
        } catch (Exception e) {
            log.error("从 ES 批量查询视频失败", e);
            return Collections.emptyList();
        }

        Map<Long, VideoDoc> videoMap = videoDocs.stream()
                .collect(Collectors.toMap(VideoDoc::getVideoId, v -> v, (a, b) -> a));

        Map<Long, Map<String, Integer>> statsMap = videoStatsRedisRepository.batchGetStats(videoIds);

        return carousels.stream()
                .map(carousel -> buildCarouselVO(carousel, videoMap.get(carousel.getVideoId()), statsMap.get(carousel.getVideoId())))
                .collect(Collectors.toList());
    }

    @Override
    public void addCarousel(AddCarouselRequest request) {
        // 1. 校验视频是否存在
        try {
            List<VideoDoc> videoDocs = videoEsRepository.batchGet(Collections.singletonList(request.getVideoId()));
            if (videoDocs.isEmpty()) {
                // throw new BusinessException("视频不存在");
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("查询视频失败: videoId={}", request.getVideoId(), e);
            // throw new BusinessException("视频查询失败");
        }

        // 2. 检查是否已存在
        Long count = carouselVideoMapper.selectCount(
                new LambdaQueryWrapper<CarouselVideo>()
                        .eq(CarouselVideo::getVideoId, request.getVideoId())
        );
        if (count > 0) {
            // throw new BusinessException("该视频已在轮播列表中");
        }

        // 3. 插入数据库
        CarouselVideo carousel = new CarouselVideo();
        carousel.setVideoId(request.getVideoId());
        carousel.setSortOrder(request.getSortOrder() != null ? request.getSortOrder() : 0);
        carousel.setStatus(request.getStatus() != null ? request.getStatus() : 1);
        carousel.setStartTime(request.getStartTime() != null ? request.getStartTime() : LocalDateTime.now());
        carousel.setEndTime(request.getEndTime() != null ? request.getEndTime() : LocalDateTime.now().plusYears(10));

        carouselVideoMapper.insert(carousel);

        // 4. 清除缓存
        clearCache();
    }

    @Override
    public void batchUpdateStatus(BatchStatusRequest request) {
        if (request.getIds() == null || request.getIds().isEmpty()) {
            return;
        }

        // 批量更新状态
        carouselVideoMapper.update(null,
                new LambdaUpdateWrapper<CarouselVideo>()
                        .in(CarouselVideo::getId, request.getIds())
                        .set(CarouselVideo::getStatus, request.getStatus())
        );

        // 清除缓存
        clearCache();
    }

    @Override
    public void updateSort(UpdateSortRequest request) {
        CarouselVideo carousel = carouselVideoMapper.selectById(request.getId());
        if (carousel == null) {
            // throw new BusinessException("轮播记录不存在");
        }

        carousel.setSortOrder(request.getSortOrder());
        carouselVideoMapper.updateById(carousel);

        // 清除缓存
        clearCache();
    }

    @Override
    public void deleteCarousel(Long id) {
        carouselVideoMapper.deleteById(id);

        // 清除缓存
        clearCache();
    }

    // ==================== 私有方法 ====================

    private CarouselVideoVO buildCarouselVO(CarouselVideo carousel, VideoDoc videoDoc, Map<String, Integer> stats) {
        CarouselVideoVO vo = new CarouselVideoVO();
        vo.setId(carousel.getId());
        vo.setVideoId(carousel.getVideoId());
        vo.setSortOrder(carousel.getSortOrder());
        vo.setStatus(carousel.getStatus());
        vo.setStartTime(carousel.getStartTime());
        vo.setEndTime(carousel.getEndTime());
        vo.setCreateTime(carousel.getCreateTime());
        vo.setUpdateTime(carousel.getUpdateTime());

        if (videoDoc != null) {
            vo.setVideoTitle(videoDoc.getTitle());
            vo.setVideoCover(processUrl(videoDoc.getCoverUrl(), minioProperties.getBucket().getCover()));
            vo.setLength(videoDoc.getDuration());
            vo.setAuthorName(videoDoc.getAuthorName());
        }

        if (stats != null) {
            vo.setPlayCount((long) stats.getOrDefault("playCount", 0));
            vo.setLikeCount((long) stats.getOrDefault("likeCount", 0));
        }

        return vo;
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

    private List<CarouselVideoVO> getCachedCarouselList(String cacheKey) {
        // 简化实现：这里可以用 JSON 序列化存储，暂时返回 null 表示未命中
        return null;
    }

    private void cacheCarouselList(String cacheKey, List<CarouselVideoVO> list) {
        // 简化实现：这里可以用 JSON 序列化存储
        // 暂时只设置一个标记，表示缓存已写入
        stringRedisTemplate.opsForValue().set(cacheKey + ":flag", "1", CAROUSEL_CACHE_TTL, TimeUnit.SECONDS);
    }

    private void clearCache() {
        stringRedisTemplate.delete(CAROUSEL_CACHE_KEY);
        stringRedisTemplate.delete(CAROUSEL_CACHE_KEY + ":flag");
    }
}

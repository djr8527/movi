package ljl.bilibili.search.service.impl;

import ljl.bilibili.search.doc.UserDoc;
import ljl.bilibili.search.doc.VideoDoc;
import ljl.bilibili.search.entity.readonly.ReadonlyUserInfo;
import ljl.bilibili.search.entity.readonly.ReadonlyUserStat;
import ljl.bilibili.search.entity.readonly.ReadonlyVideoData;
import ljl.bilibili.search.entity.readonly.ReadonlyVideoInfo;
import ljl.bilibili.search.mapper.UserInfoReadMapper;
import ljl.bilibili.search.mapper.UserStatReadMapper;
import ljl.bilibili.search.mapper.VideoDataReadMapper;
import ljl.bilibili.search.mapper.VideoInfoReadMapper;
import ljl.bilibili.search.repository.UserEsRepository;
import ljl.bilibili.search.repository.VideoEsRepository;
import ljl.bilibili.search.repository.VideoStatsRedisRepository;
import ljl.bilibili.search.repository.RankingRedisRepository;
import ljl.bilibili.search.service.HotScoreService;
import ljl.bilibili.search.service.SyncService;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class SyncServiceImpl implements SyncService {

    private static final int BATCH_SIZE = 500;
    private static final String SYNC_LOCK_VIDEO = "search:sync:lock:video";
    private static final String SYNC_LOCK_USER = "search:sync:lock:user";

    private final ExecutorService syncExecutor = Executors.newFixedThreadPool(4);
    private final Semaphore bulkSemaphore = new Semaphore(2);

    @Resource
    private VideoInfoReadMapper videoInfoReadMapper;
    @Resource
    private VideoDataReadMapper videoDataReadMapper;
    @Resource
    private UserInfoReadMapper userInfoReadMapper;
    @Resource
    private UserStatReadMapper userStatReadMapper;
    @Resource
    private VideoEsRepository videoEsRepository;
    @Resource
    private UserEsRepository userEsRepository;
    @Resource
    private VideoStatsRedisRepository videoStatsRedisRepository;
    @Resource
    private RankingRedisRepository rankingRedisRepository;
    @Resource
    private HotScoreService hotScoreService;
    @Resource
    private RedissonClient redissonClient;

    @Override
    public String syncAllVideos() {
        RLock lock = redissonClient.getLock(SYNC_LOCK_VIDEO);
        if (!lock.tryLock()) {
            return "视频全量同步正在执行中，请勿重复触发";
        }
        try {
            return doSyncAllVideos();
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    private String doSyncAllVideos() {
        long startTime = System.currentTimeMillis();
        log.info("开始全量同步视频...");

        int totalCount = videoInfoReadMapper.selectCount(null).intValue();
        if (totalCount == 0) {
            return "视频总数为 0，无需同步";
        }

        // 预查所有 userInfo（填充 authorName）
        List<ReadonlyUserInfo> allUsers = userInfoReadMapper.selectList(null);
        Map<Long, String> userIdToNickName = new HashMap<>(allUsers.size());
        for (ReadonlyUserInfo user : allUsers) {
            userIdToNickName.put(user.getUserId(), user.getNickName());
        }

        // 预查所有 videoData（初始化 Redis stats + 计算 hotScore）
        List<ReadonlyVideoData> allVideoData = videoDataReadMapper.selectList(null);
        Map<Long, ReadonlyVideoData> videoIdToData = new HashMap<>(allVideoData.size());
        for (ReadonlyVideoData vd : allVideoData) {
            videoIdToData.put(vd.getVideoId(), vd);
        }

        // 分批并行同步
        int totalPages = (totalCount + BATCH_SIZE - 1) / BATCH_SIZE;
        List<CompletableFuture<Void>> futures = new ArrayList<>(totalPages);

        for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
            final int currentPage = pageNum;
            CompletableFuture<Void> future = CompletableFuture.runAsync(() -> {
                try {
                    bulkSemaphore.acquire();
                    try {
                        syncVideoBatch(currentPage, userIdToNickName, videoIdToData);
                    } finally {
                        bulkSemaphore.release();
                    }
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    log.error("视频同步第 {} 页失败", currentPage, e);
                }
            }, syncExecutor);
            futures.add(future);
        }

        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();

        long cost = System.currentTimeMillis() - startTime;
        String msg = String.format("视频全量同步完成，共 %d 条，耗时 %d ms", totalCount, cost);
        log.info(msg);
        return msg;
    }

    private void syncVideoBatch(int pageNum, Map<Long, String> userIdToNickName,
                                Map<Long, ReadonlyVideoData> videoIdToData) throws Exception {
        Page<ReadonlyVideoInfo> page = new Page<>(pageNum, BATCH_SIZE);
        videoInfoReadMapper.selectPage(page, null);
        List<ReadonlyVideoInfo> records = page.getRecords();

        List<VideoDoc> docs = new ArrayList<>(records.size());
        for (ReadonlyVideoInfo video : records) {
            VideoDoc doc = new VideoDoc();
            doc.setVideoId(video.getId());
            doc.setTitle(video.getTitle());
            doc.setDescription(video.getIntro());
            doc.setCategory(video.getCategory());
            doc.setAuthorId(video.getUserId());
            doc.setAuthorName(userIdToNickName.getOrDefault(video.getUserId(), ""));
            doc.setCoverUrl(video.getCoverUrl());
            doc.setVideoUrl(video.getVideoUrl());
            doc.setDuration(parseDuration(video.getDuration()));
            doc.setStatus(String.valueOf(video.getStatus()));
            doc.setPublishTime(video.getCreateTime());

            // 查 videoData 计算 hotScore + 初始化 Redis stats
            ReadonlyVideoData vd = videoIdToData.get(video.getId());
            int playCount = 0, likeCount = 0, collectCount = 0, danmakuCount = 0, commentCount = 0;
            if (vd != null) {
                playCount = longToInt(vd.getPlayCount());
                likeCount = longToInt(vd.getLikeCount());
                collectCount = longToInt(vd.getCollectCount());
                danmakuCount = longToInt(vd.getDanmakuCount());
                commentCount = longToInt(vd.getCommentCount());
            }

            LocalDateTime publishTime = video.getCreateTime() != null ? video.getCreateTime() : LocalDateTime.now();
            float hotScore = hotScoreService.calculate(playCount, likeCount, collectCount,
                    commentCount, danmakuCount, publishTime);
            doc.setHotScore(hotScore);
            docs.add(doc);

            // 初始化 Redis stats
            Map<String, Integer> stats = new HashMap<>(8);
            stats.put("playCount", playCount);
            stats.put("likeCount", likeCount);
            stats.put("collectCount", collectCount);
            stats.put("danmakuCount", danmakuCount);
            stats.put("commentCount", commentCount);
            videoStatsRedisRepository.setStats(video.getId(), stats);
            videoStatsRedisRepository.setLastStats(video.getId(), stats);
        }

        videoEsRepository.bulkUpsert(docs);
        log.info("视频同步第 {} 页完成，{} 条", pageNum, docs.size());
    }

    @Override
    public String syncAllUsers() {
        RLock lock = redissonClient.getLock(SYNC_LOCK_USER);
        if (!lock.tryLock()) {
            return "用户全量同步正在执行中，请勿重复触发";
        }
        try {
            return doSyncAllUsers();
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    private String doSyncAllUsers() {
        long startTime = System.currentTimeMillis();
        log.info("开始全量同步用户...");

        int totalCount = userInfoReadMapper.selectCount(null).intValue();
        if (totalCount == 0) {
            return "用户总数为 0，无需同步";
        }

        // 预查 userStat
        List<ReadonlyUserStat> allStats = userStatReadMapper.selectList(null);
        Map<Long, ReadonlyUserStat> userStatMap = new HashMap<>(allStats.size());
        for (ReadonlyUserStat stat : allStats) {
            userStatMap.put(stat.getUserId(), stat);
        }

        int totalPages = (totalCount + BATCH_SIZE - 1) / BATCH_SIZE;
        List<CompletableFuture<Void>> futures = new ArrayList<>(totalPages);

        for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
            final int currentPage = pageNum;
            CompletableFuture<Void> future = CompletableFuture.runAsync(() -> {
                try {
                    bulkSemaphore.acquire();
                    try {
                        syncUserBatch(currentPage, userStatMap);
                    } finally {
                        bulkSemaphore.release();
                    }
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    log.error("用户同步第 {} 页失败", currentPage, e);
                }
            }, syncExecutor);
            futures.add(future);
        }

        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();

        long cost = System.currentTimeMillis() - startTime;
        String msg = String.format("用户全量同步完成，共 %d 条，耗时 %d ms", totalCount, cost);
        log.info(msg);
        return msg;
    }

    private void syncUserBatch(int pageNum, Map<Long, ReadonlyUserStat> userStatMap) throws Exception {
        Page<ReadonlyUserInfo> page = new Page<>(pageNum, BATCH_SIZE);
        userInfoReadMapper.selectPage(page, null);
        List<ReadonlyUserInfo> records = page.getRecords();

        List<UserDoc> docs = new ArrayList<>(records.size());
        for (ReadonlyUserInfo user : records) {
            UserDoc doc = new UserDoc();
            doc.setId(user.getUserId());
            doc.setNickname(user.getNickName());
            doc.setIntro(user.getIntro());
            doc.setCover(user.getAvatar());

            ReadonlyUserStat stat = userStatMap.get(user.getUserId());
            if (stat != null && stat.getVideoCount() != null) {
                doc.setVideoCount(stat.getVideoCount());
            }
            docs.add(doc);
        }

        userEsRepository.bulkUpsert(docs);
        log.info("用户同步第 {} 页完成，{} 条", pageNum, docs.size());
    }

    private int longToInt(Long value) {
        return value != null ? value.intValue() : 0;
    }

    private Integer parseDuration(String duration) {
        if (duration == null || duration.isEmpty()) return null;
        try {
            return Integer.parseInt(duration);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public String initRanking() {
        long startTime = System.currentTimeMillis();
        log.info("开始初始化排行榜...");

        List<ReadonlyVideoData> allVideoData = videoDataReadMapper.selectList(null);
        if (allVideoData.isEmpty()) {
            return "视频统计数据为空，无需初始化排行榜";
        }

        int successCount = 0;
        for (ReadonlyVideoData vd : allVideoData) {
            try {
                int playCount = longToInt(vd.getPlayCount());
                int likeCount = longToInt(vd.getLikeCount());
                int collectCount = longToInt(vd.getCollectCount());
                int danmakuCount = longToInt(vd.getDanmakuCount());
                int commentCount = longToInt(vd.getCommentCount());

                double weightedScore = playCount * 1.0
                        + likeCount * 3.0
                        + collectCount * 4.0
                        + commentCount * 2.0
                        + danmakuCount * 1.0;

                // 即使 score 为 0 也写入排行榜，确保视频能展示
                rankingRedisRepository.incrementScore(vd.getVideoId(), Math.max(weightedScore, 0.001));
                successCount++;
            } catch (Exception e) {
                log.warn("初始化排行榜失败: videoId={}", vd.getVideoId(), e);
            }
        }

        long cost = System.currentTimeMillis() - startTime;
        String msg = String.format("排行榜初始化完成，共处理 %d 条，成功 %d 条，耗时 %d ms",
                allVideoData.size(), successCount, cost);
        log.info(msg);
        return msg;
    }
}

package ljl.bilibili.movivideointeract.controller.like;

import com.fasterxml.jackson.databind.ObjectMapper;
import ljl.bilibili.movivideointeract.mapper.stats.VideoStatsMapper;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.request.like.LikeRequest;
import ljl.bilibili.movivideointeract.model.request.like.LikeSingletonRequest;
import lombok.var;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 点赞功能并发测试
 * 测试并发场景下的数据一致性和性能
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@DisplayName("点赞Controller并发测试")
@Transactional
class LikeControllerConcurrencyTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private VideoStatsMapper videoDataMapper;

    private Long testUserId;
    private Long testVideoId;
    private static final int THREAD_COUNT = 50; // 并发线程数
    private static final int REQUESTS_PER_THREAD = 10; // 每个线程的请求数
    
    // 测试报告保存目录
    private static final String REPORT_DIR = "target/test-reports";

    @BeforeEach
    void setUp() {
        testUserId = 1001L;
        testVideoId = getFirstVideoIdFromDb();
    }

    private Long getFirstVideoIdFromDb() {
        var videoDataList = videoDataMapper.selectList(null);
        if (videoDataList != null && !videoDataList.isEmpty()) {
            return videoDataList.get(0).getVideoId();
        }
        return 1L;
    }

    /**
     * 保存测试报告到文件
     */
    private void saveTestReport(String testName, StringBuilder report) {
        try {
            // 确保目录存在
            Files.createDirectories(Paths.get(REPORT_DIR));
            
            // 生成文件名（包含时间戳）
            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
            String fileName = String.format("%s/%s_%s.txt", REPORT_DIR, testName, timestamp);
            
            // 写入文件
            try (PrintWriter writer = new PrintWriter(new FileWriter(fileName, true))) {
                writer.println("==========================================");
                writer.println("测试时间: " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
                writer.println("==========================================");
                writer.println(report.toString());
                writer.println("==========================================");
            }
            
            System.out.println("\n测试报告已保存到: " + fileName);
        } catch (IOException e) {
            System.err.println("保存测试报告失败: " + e.getMessage());
        }
    }

    @Test
    @DisplayName("并发点赞测试 - 同一用户对同一视频多次点赞")
    void testConcurrentLike_SameUserSameVideo() throws Exception {
        // 场景：同一用户并发对同一视频点赞多次
        // 预期：只有第一次点赞成功，后续重复点赞应该被去重
        
        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        CountDownLatch latch = new CountDownLatch(THREAD_COUNT * REQUESTS_PER_THREAD);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger duplicateCount = new AtomicInteger(0);
        List<Future<Boolean>> futures = new ArrayList<>();

        long startTime = System.currentTimeMillis();

        for (int i = 0; i < THREAD_COUNT; i++) {
            final int threadId = i;
            Future<Boolean> future = executor.submit(() -> {
                for (int j = 0; j < REQUESTS_PER_THREAD; j++) {
                    try {
                        LikeRequest request = new LikeRequest();
                        request.setBizId(testVideoId);
                        request.setBizType(1); // BIZ_VIDEO = 1
                        request.setNonce(UUID.randomUUID().toString());

                        int status = mockMvc.perform(post("/interact/like/like")
                                        .header("Test-User-Id", testUserId.toString())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(request)))
                                .andReturn()
                                .getResponse()
                                .getStatus();

                        if (status == 200) {
                            successCount.incrementAndGet();
                        }
                    } catch (Exception e) {
                        System.err.println("线程 " + threadId + " 请求失败: " + e.getMessage());
                    } finally {
                        latch.countDown();
                    }
                }
                return true;
            });
            futures.add(future);
        }

        // 等待所有请求完成
        boolean completed = latch.await(30, TimeUnit.SECONDS);
        assertTrue(completed, "测试超时，部分请求未完成");

        long endTime = System.currentTimeMillis();
        long totalTime = endTime - startTime;

        // 等待所有任务完成
        for (Future<Boolean> future : futures) {
            future.get();
        }

        executor.shutdown();

        StringBuilder report = new StringBuilder();
        report.append("并发点赞测试结果\n");
        report.append("==========================================\n");
        report.append("并发线程数: ").append(THREAD_COUNT).append("\n");
        report.append("每线程请求数: ").append(REQUESTS_PER_THREAD).append("\n");
        report.append("总请求数: ").append(THREAD_COUNT * REQUESTS_PER_THREAD).append("\n");
        report.append("成功响应数: ").append(successCount.get()).append("\n");
        report.append("总耗时: ").append(totalTime).append(" ms\n");
        report.append("QPS: ").append(String.format("%.2f", THREAD_COUNT * REQUESTS_PER_THREAD * 1000.0 / totalTime)).append("\n");
        report.append("平均响应时间: ").append(String.format("%.2f", totalTime * 1.0 / (THREAD_COUNT * REQUESTS_PER_THREAD))).append(" ms\n");
        
        System.out.println("\n==========================================");
        System.out.println("并发点赞测试结果");
        System.out.println("==========================================");
        System.out.println(report.toString());
        System.out.println("==========================================\n");
        
        // 保存报告到文件
        saveTestReport("ConcurrentLike_SameUserSameVideo", report);

        // 验证：所有请求都应该返回成功（即使重复点赞也会返回200）
        assertEquals(THREAD_COUNT * REQUESTS_PER_THREAD, successCount.get(), 
                "所有请求都应该返回成功状态码");
    }

    @Test
    @DisplayName("并发点赞测试 - 不同用户对同一视频点赞")
    void testConcurrentLike_DifferentUsersSameVideo() throws Exception {
        // 场景：多个不同用户并发对同一视频点赞
        // 预期：所有用户的点赞都应该成功
        
        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        CountDownLatch latch = new CountDownLatch(THREAD_COUNT);
        AtomicInteger successCount = new AtomicInteger(0);
        Set<Long> successfulUsers = ConcurrentHashMap.newKeySet();

        long startTime = System.currentTimeMillis();

        for (int i = 0; i < THREAD_COUNT; i++) {
            final Long userId = 1000L + i; // 不同用户ID
            executor.submit(() -> {
                try {
                    LikeRequest request = new LikeRequest();
                    request.setBizId(testVideoId);
                    request.setBizType(1); // BIZ_VIDEO = 1
                    request.setNonce(UUID.randomUUID().toString());

                    int status = mockMvc.perform(post("/interact/like/like")
                                    .header("Test-User-Id", userId.toString())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(objectMapper.writeValueAsString(request)))
                            .andReturn()
                            .getResponse()
                            .getStatus();

                    if (status == 200) {
                        successCount.incrementAndGet();
                        successfulUsers.add(userId);
                    }
                } catch (Exception e) {
                    System.err.println("用户 " + userId + " 点赞失败: " + e.getMessage());
                } finally {
                    latch.countDown();
                }
            });
        }

        boolean completed = latch.await(30, TimeUnit.SECONDS);
        assertTrue(completed, "测试超时");

        long endTime = System.currentTimeMillis();
        long totalTime = endTime - startTime;

        executor.shutdown();

        StringBuilder report = new StringBuilder();
        report.append("多用户并发点赞测试结果\n");
        report.append("==========================================\n");
        report.append("并发用户数: ").append(THREAD_COUNT).append("\n");
        report.append("成功点赞用户数: ").append(successfulUsers.size()).append("\n");
        report.append("成功响应数: ").append(successCount.get()).append("\n");
        report.append("总耗时: ").append(totalTime).append(" ms\n");
        report.append("QPS: ").append(String.format("%.2f", THREAD_COUNT * 1000.0 / totalTime)).append("\n");
        
        System.out.println("\n==========================================");
        System.out.println("多用户并发点赞测试结果");
        System.out.println("==========================================");
        System.out.println(report.toString());
        System.out.println("==========================================\n");
        
        saveTestReport("ConcurrentLike_DifferentUsersSameVideo", report);

        // 验证：所有用户都应该成功点赞
        assertEquals(THREAD_COUNT, successCount.get(), 
                "所有用户的点赞请求都应该成功");
        assertEquals(THREAD_COUNT, successfulUsers.size(), 
                "所有用户都应该成功点赞");
    }

    @Test
    @DisplayName("并发点赞取消测试 - 同一用户对同一视频并发点赞和取消")
    void testConcurrentLikeAndUnLike() throws Exception {
        // 场景：同一用户并发执行点赞和取消点赞操作
        // 预期：最终状态应该是一致的（要么已点赞，要么未点赞）
        
        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        CountDownLatch latch = new CountDownLatch(THREAD_COUNT);
        AtomicInteger likeSuccessCount = new AtomicInteger(0);
        AtomicInteger unLikeSuccessCount = new AtomicInteger(0);

        long startTime = System.currentTimeMillis();

        // 一半线程执行点赞，一半执行取消点赞
        for (int i = 0; i < THREAD_COUNT; i++) {
            final boolean isLike = i % 2 == 0;
            executor.submit(() -> {
                try {
                    LikeRequest request = new LikeRequest();
                    request.setBizId(testVideoId);
                    request.setBizType(1);
                    request.setNonce(UUID.randomUUID().toString());

                    String endpoint = isLike ? "/interact/like/like" : "/interact/like/unLike";
                    
                    int status = mockMvc.perform(post(endpoint)
                                    .header("Test-User-Id", testUserId.toString())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(objectMapper.writeValueAsString(request)))
                            .andReturn()
                            .getResponse()
                            .getStatus();

                    if (status == 200) {
                        if (isLike) {
                            likeSuccessCount.incrementAndGet();
                        } else {
                            unLikeSuccessCount.incrementAndGet();
                        }
                    }
                } catch (Exception e) {
                    System.err.println("操作失败: " + e.getMessage());
                } finally {
                    latch.countDown();
                }
            });
        }

        boolean completed = latch.await(30, TimeUnit.SECONDS);
        assertTrue(completed, "测试超时");

        long endTime = System.currentTimeMillis();
        long totalTime = endTime - startTime;

        executor.shutdown();

        StringBuilder report = new StringBuilder();
        report.append("并发点赞/取消测试结果\n");
        report.append("==========================================\n");
        report.append("并发操作数: ").append(THREAD_COUNT).append("\n");
        report.append("点赞成功数: ").append(likeSuccessCount.get()).append("\n");
        report.append("取消点赞成功数: ").append(unLikeSuccessCount.get()).append("\n");
        report.append("总耗时: ").append(totalTime).append(" ms\n");
        report.append("QPS: ").append(String.format("%.2f", THREAD_COUNT * 1000.0 / totalTime)).append("\n");
        
        System.out.println("\n==========================================");
        System.out.println("并发点赞/取消测试结果");
        System.out.println("==========================================");
        System.out.println(report.toString());
        System.out.println("==========================================\n");
        
        saveTestReport("ConcurrentLikeAndUnLike", report);

        // 验证：所有操作都应该返回成功
        assertEquals(THREAD_COUNT, likeSuccessCount.get() + unLikeSuccessCount.get(), 
                "所有操作都应该成功");
    }

    @Test
    @DisplayName("并发查询测试 - 多用户并发查询点赞信息")
    void testConcurrentQuery() throws Exception {
        // 场景：多个用户并发查询同一视频的点赞信息
        // 预期：所有查询都应该成功返回
        
        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        CountDownLatch latch = new CountDownLatch(THREAD_COUNT);
        AtomicInteger successCount = new AtomicInteger(0);
        List<Long> responseTimes = new CopyOnWriteArrayList<>();

        long startTime = System.currentTimeMillis();

        for (int i = 0; i < THREAD_COUNT; i++) {
            final Long userId = 1000L + i;
            executor.submit(() -> {
                try {
                    LikeSingletonRequest request = new LikeSingletonRequest();
                    request.setBizId(testVideoId);
                    request.setBizType(BizContentType.BIZ_VIDEO);
                    
                    long requestStart = System.currentTimeMillis();
                    
                    mockMvc.perform(post("/interact/like/getLikeInfo")
                                    .header("Test-User-Id", userId.toString())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(objectMapper.writeValueAsString(request)))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.code").value(200))
                            .andExpect(jsonPath("$.data.likeCount").exists())
                            .andExpect(jsonPath("$.data.liked").exists());

                    long requestEnd = System.currentTimeMillis();
                    responseTimes.add(requestEnd - requestStart);
                    successCount.incrementAndGet();
                } catch (Exception e) {
                    System.err.println("用户 " + userId + " 查询失败: " + e.getMessage());
                } finally {
                    latch.countDown();
                }
            });
        }

        boolean completed = latch.await(30, TimeUnit.SECONDS);
        assertTrue(completed, "测试超时");

        long endTime = System.currentTimeMillis();
        long totalTime = endTime - startTime;

        executor.shutdown();

        // 计算统计信息
        OptionalDouble avgResponseTime = responseTimes.stream()
                .mapToLong(Long::longValue)
                .average();
        OptionalLong maxResponseTime = responseTimes.stream()
                .mapToLong(Long::longValue)
                .max();
        OptionalLong minResponseTime = responseTimes.stream()
                .mapToLong(Long::longValue)
                .min();

        StringBuilder report = new StringBuilder();
        report.append("并发查询测试结果\n");
        report.append("==========================================\n");
        report.append("并发查询数: ").append(THREAD_COUNT).append("\n");
        report.append("成功查询数: ").append(successCount.get()).append("\n");
        report.append("总耗时: ").append(totalTime).append(" ms\n");
        report.append("QPS: ").append(String.format("%.2f", THREAD_COUNT * 1000.0 / totalTime)).append("\n");
        if (avgResponseTime.isPresent()) {
            report.append("平均响应时间: ").append(String.format("%.2f", avgResponseTime.getAsDouble())).append(" ms\n");
        }
        if (maxResponseTime.isPresent()) {
            report.append("最大响应时间: ").append(maxResponseTime.getAsLong()).append(" ms\n");
        }
        if (minResponseTime.isPresent()) {
            report.append("最小响应时间: ").append(minResponseTime.getAsLong()).append(" ms\n");
        }
        
        System.out.println("\n==========================================");
        System.out.println("并发查询测试结果");
        System.out.println("==========================================");
        System.out.println(report.toString());
        System.out.println("==========================================\n");
        
        saveTestReport("ConcurrentQuery", report);

        assertEquals(THREAD_COUNT, successCount.get(), 
                "所有查询都应该成功");
    }
}


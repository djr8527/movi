package ljl.bilibili.movivideointeract.controller.like;

import com.fasterxml.jackson.databind.ObjectMapper;
import ljl.bilibili.movivideointeract.mapper.stats.VideoStatsMapper;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.request.like.LikeBatchQueryRequest;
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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 点赞功能压力测试
 * 测试高并发场景下的系统性能和稳定性
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@DisplayName("点赞Controller压力测试")
@Transactional
class LikeControllerLoadTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private VideoStatsMapper videoDataMapper;

    private Long testUserId;
    private List<Long> testVideoIds;
    private static final int HIGH_LOAD_THREAD_COUNT = 100; // 高并发线程数
    private static final int HIGH_LOAD_REQUESTS_PER_THREAD = 20; // 每个线程的请求数
    private static final int PRESSURE_TEST_DURATION_SECONDS = 30; // 压测持续时间（秒）
    
    // 测试报告保存目录
    private static final String REPORT_DIR = "target/test-reports";

    @BeforeEach
    void setUp() {
        testUserId = 1001L;
        testVideoIds = getVideoIdsFromDb(10); // 获取10个视频ID用于测试
    }

    private Long getFirstVideoIdFromDb() {
        var videoDataList = videoDataMapper.selectList(null);
        if (videoDataList != null && !videoDataList.isEmpty()) {
            return videoDataList.get(0).getVideoId();
        }
        return 1L;
    }

    private List<Long> getVideoIdsFromDb(int count) {
        var videoDataList = videoDataMapper.selectList(null);
        List<Long> videoIds = new ArrayList<>();
        if (videoDataList != null && !videoDataList.isEmpty()) {
            for (int i = 0; i < Math.min(count, videoDataList.size()); i++) {
                videoIds.add(videoDataList.get(i).getVideoId());
            }
        } else {
            // 如果数据库为空，生成测试ID
            for (long i = 1; i <= count; i++) {
                videoIds.add(i);
            }
        }
        return videoIds;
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
    @DisplayName("高并发点赞压测 - 持续30秒")
    void testHighLoadLike_PressureTest() throws Exception {
        // 场景：持续30秒的高并发点赞请求
        // 目标：测试系统在高负载下的稳定性和性能
        
        ExecutorService executor = Executors.newFixedThreadPool(HIGH_LOAD_THREAD_COUNT);
        AtomicInteger totalRequests = new AtomicInteger(0);
        AtomicInteger successRequests = new AtomicInteger(0);
        AtomicInteger errorRequests = new AtomicInteger(0);
        AtomicLong totalResponseTime = new AtomicLong(0);
        List<Long> responseTimes = new CopyOnWriteArrayList<>();
        
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicBoolean running = new AtomicBoolean(true);

        // 启动压测线程
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < HIGH_LOAD_THREAD_COUNT; i++) {
            final int threadId = i;
            Future<?> future = executor.submit(() -> {
                try {
                    startLatch.await(); // 等待所有线程准备就绪
                    
                    while (running.get()) {
                        try {
                            // 随机选择一个视频
                            Long videoId = testVideoIds.get(
                                    new Random().nextInt(testVideoIds.size()));
                            
                            LikeRequest request = new LikeRequest();
                            request.setBizId(videoId);
                            request.setBizType(1); // BIZ_VIDEO = 1
                            request.setNonce(UUID.randomUUID().toString());

                            long requestStart = System.currentTimeMillis();
                            
                            int status = mockMvc.perform(post("/interact/like/like")
                                            .header("Test-User-Id", (testUserId + threadId))
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .content(objectMapper.writeValueAsString(request)))
                                    .andReturn()
                                    .getResponse()
                                    .getStatus();

                            long requestEnd = System.currentTimeMillis();
                            long responseTime = requestEnd - requestStart;
                            
                            totalRequests.incrementAndGet();
                            totalResponseTime.addAndGet(responseTime);
                            responseTimes.add(responseTime);
                            
                            if (status == 200) {
                                successRequests.incrementAndGet();
                            } else {
                                errorRequests.incrementAndGet();
                            }
                            
                            // 控制请求频率，避免过载
                            Thread.sleep(10);
                        } catch (Exception e) {
                            errorRequests.incrementAndGet();
                            totalRequests.incrementAndGet();
                        }
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            futures.add(future);
        }

        // 开始压测
        System.out.println("\n==========================================");
        System.out.println("开始高并发点赞压测");
        System.out.println("==========================================");
        System.out.println("并发线程数: " + HIGH_LOAD_THREAD_COUNT);
        System.out.println("压测时长: " + PRESSURE_TEST_DURATION_SECONDS + " 秒");
        System.out.println("==========================================\n");
        
        long testStartTime = System.currentTimeMillis();
        startLatch.countDown(); // 所有线程开始执行

        // 运行指定时间
        Thread.sleep(PRESSURE_TEST_DURATION_SECONDS * 1000L);
        running.set(false); // 停止压测

        // 等待所有线程完成
        for (Future<?> future : futures) {
            try {
                future.get(5, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                future.cancel(true);
            }
        }

        long testEndTime = System.currentTimeMillis();
        long totalTime = testEndTime - testStartTime;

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
        
        // 计算百分位
        List<Long> sortedTimes = new ArrayList<>(responseTimes);
        Collections.sort(sortedTimes);
        long p50 = sortedTimes.isEmpty() ? 0 : 
                sortedTimes.get((int) (sortedTimes.size() * 0.5));
        long p90 = sortedTimes.isEmpty() ? 0 : 
                sortedTimes.get((int) (sortedTimes.size() * 0.9));
        long p99 = sortedTimes.isEmpty() ? 0 : 
                sortedTimes.get((int) (sortedTimes.size() * 0.99));

        // 生成测试报告
        StringBuilder report = new StringBuilder();
        report.append("高并发点赞压测报告\n");
        report.append("==========================================\n");
        report.append("压测时长: ").append(String.format("%.2f", totalTime / 1000.0)).append(" 秒\n");
        report.append("总请求数: ").append(totalRequests.get()).append("\n");
        report.append("成功请求数: ").append(successRequests.get()).append("\n");
        report.append("失败请求数: ").append(errorRequests.get()).append("\n");
        report.append("成功率: ").append(String.format("%.2f%%", 
                (successRequests.get() * 100.0 / totalRequests.get()))).append("\n");
        report.append("QPS: ").append(String.format("%.2f", 
                (totalRequests.get() * 1000.0 / totalTime))).append("\n");
        if (avgResponseTime.isPresent()) {
            report.append("平均响应时间: ").append(String.format("%.2f", avgResponseTime.getAsDouble())).append(" ms\n");
        }
        if (minResponseTime.isPresent()) {
            report.append("最小响应时间: ").append(minResponseTime.getAsLong()).append(" ms\n");
        }
        report.append("P50响应时间: ").append(p50).append(" ms\n");
        report.append("P90响应时间: ").append(p90).append(" ms\n");
        report.append("P99响应时间: ").append(p99).append(" ms\n");
        if (maxResponseTime.isPresent()) {
            report.append("最大响应时间: ").append(maxResponseTime.getAsLong()).append(" ms\n");
        }
        
        // 打印测试报告
        System.out.println("\n==========================================");
        System.out.println("高并发点赞压测报告");
        System.out.println("==========================================");
        System.out.println(report.toString());
        System.out.println("==========================================\n");
        
        saveTestReport("HighLoadLike_PressureTest", report);

        // 验证：成功率应该大于95%
        double successRate = successRequests.get() * 100.0 / totalRequests.get();
        assertTrue(successRate >= 95.0, 
                "成功率应该大于95%，实际: " + String.format("%.2f%%", successRate));
    }

    @Test
    @DisplayName("批量查询压测 - 高并发批量查询")
    void testHighLoadBatchQuery() throws Exception {
        // 场景：高并发批量查询点赞信息
        // 目标：测试批量查询接口的性能
        
        ExecutorService executor = Executors.newFixedThreadPool(50);
        CountDownLatch latch = new CountDownLatch(50);
        AtomicInteger successCount = new AtomicInteger(0);
        List<Long> responseTimes = new CopyOnWriteArrayList<>();

        long startTime = System.currentTimeMillis();

        for (int i = 0; i < 50; i++) {
            final int threadId = i;
            executor.submit(() -> {
                try {
                    LikeBatchQueryRequest request = new LikeBatchQueryRequest();
                    // 每个请求查询3-5个视频
                    List<Long> queryIds = testVideoIds.subList(0, 
                            Math.min(5, testVideoIds.size()));
                    request.setBizIds(queryIds);
                    request.setBizType(1); // BIZ_VIDEO = 1

                    long requestStart = System.currentTimeMillis();
                    
                    int status = mockMvc.perform(post("/interact/like/getLikeInfoBatch")
                                    .header("Test-User-Id", (testUserId + threadId))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(objectMapper.writeValueAsString(request)))
                            .andReturn()
                            .getResponse()
                            .getStatus();

                    long requestEnd = System.currentTimeMillis();
                    responseTimes.add(requestEnd - requestStart);
                    
                    if (status == 200) {
                        successCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    System.err.println("线程 " + threadId + " 查询失败: " + e.getMessage());
                } finally {
                    latch.countDown();
                }
            });
        }

        boolean completed = latch.await(60, TimeUnit.SECONDS);
        assertTrue(completed, "测试超时");

        long endTime = System.currentTimeMillis();
        long totalTime = endTime - startTime;

        executor.shutdown();

        OptionalDouble avgResponseTime = responseTimes.stream()
                .mapToLong(Long::longValue)
                .average();

        StringBuilder report = new StringBuilder();
        report.append("批量查询压测结果\n");
        report.append("==========================================\n");
        report.append("并发查询数: 50\n");
        report.append("成功查询数: ").append(successCount.get()).append("\n");
        report.append("总耗时: ").append(totalTime).append(" ms\n");
        report.append("QPS: ").append(String.format("%.2f", 50 * 1000.0 / totalTime)).append("\n");
        if (avgResponseTime.isPresent()) {
            report.append("平均响应时间: ").append(String.format("%.2f", avgResponseTime.getAsDouble())).append(" ms\n");
        }
        
        System.out.println("\n==========================================");
        System.out.println("批量查询压测结果");
        System.out.println("==========================================");
        System.out.println(report.toString());
        System.out.println("==========================================\n");
        
        saveTestReport("BatchQueryLoadTest", report);

        assertEquals(50, successCount.get(), "所有查询都应该成功");
    }

    @Test
    @DisplayName("混合场景压测 - 点赞、取消、查询混合")
    void testMixedOperationsLoadTest() throws Exception {
        // 场景：混合操作（点赞、取消点赞、查询）的高并发压测
        // 目标：测试系统在混合负载下的表现
        
        ExecutorService executor = Executors.newFixedThreadPool(80);
        CountDownLatch latch = new CountDownLatch(80);
        AtomicInteger likeCount = new AtomicInteger(0);
        AtomicInteger unLikeCount = new AtomicInteger(0);
        AtomicInteger queryCount = new AtomicInteger(0);
        AtomicInteger errorCount = new AtomicInteger(0);

        long startTime = System.currentTimeMillis();

        // 30% 点赞，30% 取消，40% 查询
        for (int i = 0; i < 80; i++) {
            final int threadId = i;
            final int operationType = i % 10; // 0-9
            executor.submit(() -> {
                try {
                    Long videoId = testVideoIds.get(
                            new Random().nextInt(testVideoIds.size()));
                    Long userId = testUserId + threadId;
                    
                    int status = 0;
                    if (operationType < 3) {
                        // 点赞操作
                        LikeRequest request = new LikeRequest();
                        request.setBizId(videoId);
                        request.setBizType(1);
                        request.setNonce(UUID.randomUUID().toString());
                        
                        status = mockMvc.perform(post("/interact/like/like")
                                        .header("Test-User-Id", userId.toString())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(request)))
                                .andReturn()
                                .getResponse()
                                .getStatus();
                        if (status == 200) likeCount.incrementAndGet();
                    } else if (operationType < 6) {
                        // 取消点赞操作
                        LikeRequest request = new LikeRequest();
                        request.setBizId(videoId);
                        request.setBizType(1);
                        request.setNonce(UUID.randomUUID().toString());
                        
                        status = mockMvc.perform(post("/interact/like/unLike")
                                        .header("Test-User-Id", userId.toString())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(request)))
                                .andReturn()
                                .getResponse()
                                .getStatus();
                        if (status == 200) unLikeCount.incrementAndGet();
                    } else {
                        // 查询操作
                        LikeSingletonRequest queryRequest = new LikeSingletonRequest();
                        queryRequest.setBizId(videoId);
                        queryRequest.setBizType(BizContentType.BIZ_VIDEO);
                        
                        status = mockMvc.perform(post("/interact/like/getLikeInfo")
                                        .header("Test-User-Id", userId.toString())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(queryRequest)))
                                .andReturn()
                                .getResponse()
                                .getStatus();
                        if (status == 200) queryCount.incrementAndGet();
                    }
                    
                    if (status != 200) {
                        errorCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                } finally {
                    latch.countDown();
                }
            });
        }

        boolean completed = latch.await(60, TimeUnit.SECONDS);
        assertTrue(completed, "测试超时");

        long endTime = System.currentTimeMillis();
        long totalTime = endTime - startTime;

        executor.shutdown();

        int totalSuccess = likeCount.get() + unLikeCount.get() + queryCount.get();
        double successRate = totalSuccess * 100.0 / 80;

        StringBuilder report = new StringBuilder();
        report.append("混合操作压测结果\n");
        report.append("==========================================\n");
        report.append("总操作数: 80\n");
        report.append("点赞成功: ").append(likeCount.get()).append("\n");
        report.append("取消点赞成功: ").append(unLikeCount.get()).append("\n");
        report.append("查询成功: ").append(queryCount.get()).append("\n");
        report.append("失败数: ").append(errorCount.get()).append("\n");
        report.append("成功率: ").append(String.format("%.2f%%", successRate)).append("\n");
        report.append("总耗时: ").append(totalTime).append(" ms\n");
        report.append("QPS: ").append(String.format("%.2f", 80 * 1000.0 / totalTime)).append("\n");
        
        System.out.println("\n==========================================");
        System.out.println("混合操作压测结果");
        System.out.println("==========================================");
        System.out.println(report.toString());
        System.out.println("==========================================\n");
        
        saveTestReport("MixedOperationsLoadTest", report);

        assertTrue(successRate >= 95.0, 
                "成功率应该大于95%，实际: " + String.format("%.2f%%", successRate));
    }
}


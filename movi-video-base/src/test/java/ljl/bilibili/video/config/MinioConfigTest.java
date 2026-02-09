package ljl.bilibili.video.config;

import io.minio.*;
import io.minio.http.Method;
import io.minio.messages.Part;
import ljl.bilibili.minio.util.CustomMinioClient;
import lombok.extern.slf4j.Slf4j;
import lombok.var;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@Slf4j
class MinioConfigTest {
    private static CustomMinioClient customMinioClient;
    private static MinioClient minioClient;

    // MinIO 配置
    private static final String ENDPOINT = "http://127.0.0.1:9000";
    private static final String ACCESS_KEY = "minioadmin";
    private static final String SECRET_KEY = "minioadmin";
    private static final String BUCKET_NAME = "test";

    // 测试用的本地视频文件路径 (请修改为你本地的实际路径)
    private static final String LOCAL_FILE_PATH = "E:\\Chorme Download\\Ireland1.mp4";
    // 上传到 MinIO 的对象名
    private static final String OBJECT_NAME = "uploaded_video.mp4";
    // 分片大小：MinIO 要求除最后一块外，最小分片必须 >= 5MB
    private static final int CHUNK_SIZE = 5 * 1024 * 1024;

    @BeforeAll
    static void init() {
        try {
            MinioAsyncClient client = MinioAsyncClient.builder()
                    .endpoint(ENDPOINT)
                    .credentials(ACCESS_KEY, SECRET_KEY)
                    .build();
            customMinioClient = new CustomMinioClient(client);

            minioClient = MinioClient.builder()
                    .endpoint(ENDPOINT)
                    .credentials(ACCESS_KEY, SECRET_KEY)
                    .build();
            log.info("minio客户端初始化成功");
        } catch (Exception e) {
            log.error("分片上传的minio客户端连接失败", e);
        }
    }

    @Test
    void customMinioClient() {
        try {
            Boolean res = customMinioClient.bucketExists(BucketExistsArgs.builder().bucket("test").build()).get();
            log.info("是否存在bucket[test]:{}",res);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void testMultipartUploadFlow() throws Exception {
        File file = new File(LOCAL_FILE_PATH);
        assertTrue(file.exists(), "测试文件不存在，请检查路径: " + LOCAL_FILE_PATH);

        long fileLength = file.length();
        // 计算总分片数
        int partCount = (int) Math.ceil((double) fileLength / CHUNK_SIZE);
        log.info("开始分片上传，文件大小: {} 字节, 分片大小: {}, 总片数: {}", fileLength, CHUNK_SIZE, partCount);

        // -----------------------------------------------------------
        // 第一步：初始化分片上传，获取 UploadId
        // -----------------------------------------------------------
        String uploadId = customMinioClient.createMultipartUploadAsync(
                BUCKET_NAME, null, OBJECT_NAME, null, null
        ).get().result().uploadId();

        assertNotNull(uploadId, "UploadId 不应为空");
        log.info("初始化成功，UploadId: {}", uploadId);

        // -----------------------------------------------------------
        // 第二步：并发上传分片
        // -----------------------------------------------------------
        List<CompletableFuture<Part>> uploadFutures = new ArrayList<>();
        List<Integer> allPartNumbers = new ArrayList<>();
        // 使用 RandomAccessFile 随机读取文件
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            for (int i = 0; i < partCount; i++) {
                int partNumber = i + 1; // 分片号必须从 1 开始
                allPartNumbers.add(partNumber);
                long startPos = (long) i * CHUNK_SIZE;
                long curPartSize = (partNumber == partCount) ? (fileLength - startPos) : CHUNK_SIZE;

                // 读取当前分片的数据
                byte[] partData = new byte[(int) curPartSize];
                raf.seek(startPos);
                raf.readFully(partData);

                // 构造输入流
                ByteArrayInputStream stream = new ByteArrayInputStream(partData);

                // 发起异步上传
                // 注意：uploadPartAsync 返回的是 UploadPartResponse，我们需要把它转换成 Part 对象用于后续合并
                CompletableFuture<Part> future = customMinioClient.uploadPartAsync(
                        BUCKET_NAME, null, OBJECT_NAME, stream, curPartSize, uploadId, partNumber, null, null
                ).thenApply(response -> {
                    // 上传成功后，构建 Part 对象 (包含 PartNumber 和 ETag)
                    log.info("分片 {} 上传完成, ETag: {}", partNumber, response.etag());
                    return new Part(partNumber, response.etag());
                });

                uploadFutures.add(future);
            }
        }

        // 等待所有分片上传完成
        CompletableFuture.allOf(uploadFutures.toArray(new CompletableFuture[0])).join();
        log.info("所有分片上传任务已结束");

        // 获取所有上传成功的 Part 信息
        List<Part> completedParts = uploadFutures.stream()
                .map(CompletableFuture::join)
                .sorted(Comparator.comparingInt(Part::partNumber)) // 必须按分片号排序
                .collect(Collectors.toList());

        // -----------------------------------------------------------
        // 第三步：查询分片进度 (ListParts) - 这是你要的功能
        // -----------------------------------------------------------
        var listPartsResponse = customMinioClient.listPartsAsync(
                BUCKET_NAME, null, OBJECT_NAME, 1000, 0, uploadId, null, null
        ).get();

        // 1. 获取已上传的分片对象列表
        List<Part> uploadedParts = listPartsResponse.result().partList();

        // 2. 提取分片号 (PartNumber)
        List<Integer> uploadedPartNumbers = uploadedParts.stream()
                .map(Part::partNumber) // 提取 partNumber
                .sorted()              // 排序，方便观察
                .collect(Collectors.toList());
        System.out.println("已上传的分片号: " + uploadedPartNumbers);

        allPartNumbers.removeAll(uploadedPartNumbers);
        List<Integer> missingPartNumbers = allPartNumbers;
        if (missingPartNumbers.isEmpty()) {
            log.info("已全部上传");
        } else {
            log.info("缺失的分片号:{}", missingPartNumbers);
        }
        log.info("MinIO 服务端已记录的分片数量: {}", listPartsResponse.result().partList().size());

        // 断言：上传的分片数 和 MinIO记录的分片数 应该一致
        assertEquals(partCount, listPartsResponse.result().partList().size(), "已上传分片数量不匹配");


        // -----------------------------------------------------------
        // 第四步：合并分片 (CompleteMultipartUpload)
        // -----------------------------------------------------------
        log.info("开始合并文件...");

        // 将 List 转为数组，这是 SDK 的要求
        Part[] partsArray = completedParts.toArray(new Part[0]);

        var writeResponse = customMinioClient.completeMultipartUploadAsync(
                BUCKET_NAME, null, OBJECT_NAME, uploadId, partsArray, null, null
        ).get();

        log.info("合并成功！文件已上传至: {}/{}", writeResponse.bucket(), writeResponse.object());
        assertNotNull(writeResponse.etag());
    }

    @Test
    void testUploadByPresignedUrls() {
        try {
            String uploadId = customMinioClient.createMultipartUploadAsync(
                    BUCKET_NAME, null, OBJECT_NAME, null, null
            ).get().result().uploadId();

            log.info("任务初始化成功, UploadId: {}", uploadId);
            Map<String, String> queryParams = new HashMap<>();
            queryParams.put("uploadId", uploadId);


            // 2. 开始切片并上传
            File file = new File(LOCAL_FILE_PATH);
            long totalSize = file.length();
            // 计算总分片数
            int chunkTotal = (int) Math.ceil((double) totalSize / CHUNK_SIZE);
           log.info("文件大小: {},,总分片数: {}",totalSize,chunkTotal);

            // 用于记录上传成功的分片信息（PartNumber + ETag），用于最后合并
            List<Part> partList = new ArrayList<>();

            // 使用 RandomAccessFile 读取文件切片
            try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
                for (int i = 0; i < chunkTotal; i++) {
                    int partNumber = i + 1; // 分片号从 1 开始
                    long offset = (long) i * CHUNK_SIZE;

                    // 计算当前分片实际大小 (最后一片可能不满 5MB)
                    int currentChunkSize = (int) Math.min(CHUNK_SIZE, totalSize - offset);
                    byte[] buffer = new byte[currentChunkSize];

                    // 读取数据
                    raf.seek(offset);
                    raf.readFully(buffer);

                    log.info("\n--- 处理第 {}/{} 片 (大小: {}) ---\n", partNumber, chunkTotal, currentChunkSize);

                    // 2.1 [模拟后端] 生成预签名 URL
                    queryParams.put("partNumber", String.valueOf(partNumber));
                    String presignedUrl = customMinioClient.getPresignedObjectUrl(
                            GetPresignedObjectUrlArgs.builder()
                                    .method(Method.PUT) // ⚠️ 必须是 PUT，因为上传分片是写操作
                                    .bucket(BUCKET_NAME)
                                    .object(OBJECT_NAME)
                                    .expiry(1, TimeUnit.HOURS) // URL 有效期，比如 1 小时
                                    .extraQueryParams(queryParams) // ⚠️ 把 uploadId 和 partNumber 塞进去
                                    .build()
                    );
                    log.info("生成预签名URL成功:{}", presignedUrl);

                    // 2.2 [模拟前端] 使用 PUT 方法上传数据
                    // 这一步实际上是在模拟浏览器行为
                    String etag = uploadPartViaHttp(presignedUrl, buffer);
                    log.info("上传成功, ETag: {}",etag);

                    // 2.3 记录分片信息
                    partList.add(new Part(partNumber, etag));
                }
            }

            log.info("\n=== 3. 所有分片上传完成，开始合并 ===");

            var writeResponse = customMinioClient.completeMultipartUploadAsync(
                    BUCKET_NAME, null, OBJECT_NAME, uploadId, partList.toArray(new Part[0]), null, null
            ).get();

            log.info("✅ 合并成功！文件已上传至 MinIO");
            log.info("ETag:{} ", writeResponse.etag());

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * [前端逻辑] 使用原生 Java Net 模拟前端发送 PUT 请求
     *
     * @return 返回 MinIO 响应头里的 ETag
     */
    private static String uploadPartViaHttp(String urlStr, byte[] data) throws Exception {
        URL url = new URL(urlStr);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();

        // 设置请求方法为 PUT
        connection.setRequestMethod("PUT");
        connection.setDoOutput(true);
        // 不需要传 Authorization 头，因为签名在 URL 里
        // connection.setRequestProperty("Content-Type", "application/octet-stream");

        // 发送数据
        try (OutputStream os = connection.getOutputStream()) {
            os.write(data);
        }

        int responseCode = connection.getResponseCode();
        if (responseCode != 200) {
            throw new RuntimeException("分片上传失败, 状态码: " + responseCode);
        }

        // 获取 ETag (MinIO 会在 Header 里返回 ETag，合并时需要用到)
        String etag = connection.getHeaderField("ETag");

        // 有些 MinIO 版本返回的 ETag 带引号，如 "xxx"，建议根据需要去引号，但 SDK 通常能处理带引号的
        // 这里原样返回即可
        return etag;
    }

    // --- ⚙️ 配置 ---
    private static final String BUCKET = "hls-test";
    private static final String FFMPEG_PATH = "D:\\Program Files (x86)\\ffmpeg\\ffmpeg-8.0.1-full_build\\bin\\ffmpeg.exe"; // 如果没配环境变量，请写绝对路径，如 "D:\\ffmpeg\\bin\\ffmpeg.exe"
    private static final String LOCAL_VIDEO_PATH = "E:\\Chorme Download\\Ireland1.mp4"; // 源视频
    private static final String TEMP_DIR = "G:\\tmp\\tmp_hls\\"; // 本地临时切片目录

    // 两个测试目录，防止文件覆盖干扰
    private static final String FOLDER_SERIAL = "benchmark/serial/";
    private static final String FOLDER_PARALLEL = "benchmark/parallel/";

    @Test
    public void compareSerialAndParallel() {
        try {
            // 1. 准备工作：生成切片 (只生成一次，用于两轮测试)
            prepareHlsFiles();
            File[] files = new File(TEMP_DIR).listFiles((dir, name) -> name.endsWith(".ts") || name.endsWith(".m3u8"));
            if (files == null || files.length == 0) {
                log.error("❌ 未找到切片文件，测试终止");
                return;
            }
            log.info("📊 待上传文件总数: {} 个", files.length);

            // --- 第一轮：串行上传 (For 循环) ---
            log.info("=================================");
            log.info("🐢 开始第一轮：串行上传 (Single Thread)");
            log.info("=================================");
            long startSerial = System.currentTimeMillis();

            runSerialUpload(files);

            long endSerial = System.currentTimeMillis();
            long costSerial = endSerial - startSerial;
            log.info("✅ 串行上传完成，耗时: {} ms", costSerial);


            // --- 第二轮：并行上传 (ThreadPool) ---
            log.info("=================================");
            log.info("🚀 开始第二轮：并行上传 (16 Threads)");
            log.info("=================================");
            long startParallel = System.currentTimeMillis();

            runParallelUpload(files);

            long endParallel = System.currentTimeMillis();
            long costParallel = endParallel - startParallel;
            log.info("✅ 并行上传完成，耗时: {} ms", costParallel);


            // --- 最终报告 ---
            printReport(files.length, costSerial, costParallel);

        } catch (Exception e) {
            log.error("测试异常", e);
        }
    }

    /**
     * 方式一：串行上传 (For 循环)
     */
    private void runSerialUpload(File[] files) {
        for (File file : files) {
            uploadOneFile(file, FOLDER_SERIAL);
        }
    }

    /**
     * 方式二：并行上传 (CompletableFuture + 线程池)
     */
    private void runParallelUpload(File[] files) {
        // 你的机器是 4 核，针对 IO 密集型任务，线程池大小建议设置为 16 (4核 * 4)
        ExecutorService executor = Executors.newFixedThreadPool(4);
        List<CompletableFuture<Void>> futures = new ArrayList<>();

        for (File file : files) {
            CompletableFuture<Void> future = CompletableFuture.runAsync(() -> {
                uploadOneFile(file, FOLDER_PARALLEL);
            }, executor);
            futures.add(future);
        }

        // 等待所有任务完成
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();

        // 关闭线程池
        executor.shutdown();
    }

    /**
     * 通用上传方法
     */
    private void uploadOneFile(File file, String folderPrefix) {
        try (FileInputStream fis = new FileInputStream(file)) {
            String objectKey = folderPrefix + file.getName();
            String contentType = file.getName().endsWith(".m3u8") ? "application/x-mpegURL" : "video/MP2T";

            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(BUCKET)
                            .object(objectKey)
                            .stream(fis, file.length(), -1)
                            .contentType(contentType)
                            .build()
            );
        } catch (Exception e) {
            log.error("上传失败: {}", file.getName());
            throw new RuntimeException(e);
        }
    }

    /**
     * 辅助：生成 HLS 切片
     */
    private void prepareHlsFiles() throws Exception {
        File targetDir = new File(TEMP_DIR);
        if (!targetDir.exists()) targetDir.mkdirs();
        // 如果已经有文件，就不重新转码了，节省测试时间
        if (targetDir.listFiles() != null && targetDir.listFiles().length > 0) {
            log.info("检测到临时目录已有文件，跳过转码步骤，直接使用现有切片。");
            return;
        }

        log.info("正在执行 FFmpeg 切片 (为了更明显的对比，建议切片多一点)...");
        // 这里把切片时间设为 2秒，故意制造大量小文件，更能测出性能差距
        ProcessBuilder builder = new ProcessBuilder(
                FFMPEG_PATH, "-i", LOCAL_VIDEO_PATH,
                "-c:v", "libx264", "-c:a", "aac",
                "-hls_time", "2", "-hls_list_size", "0", "-f", "hls",
                TEMP_DIR + "index.m3u8"
        );
        builder.redirectErrorStream(true);
        Process process = builder.start();
        process.waitFor();
        log.info("切片生成完毕。");
    }

    private void printReport(int fileCount, long serialTime, long parallelTime) {
        System.out.println("\n\n");
        System.out.println("################################################");
        System.out.println("              性能对比测试报告                   ");
        System.out.println("################################################");
        System.out.printf(" 💻 机器环境: 4 Core / 16 GB RAM%n");
        System.out.printf(" 📂 文件总数: %d 个%n", fileCount);
        System.out.println("------------------------------------------------");
        System.out.printf(" 🐢 串行耗时: %d ms (%.2f 秒)%n", serialTime, serialTime / 1000.0);
        System.out.printf(" 🚀 并行耗时: %d ms (%.2f 秒)%n", parallelTime, parallelTime / 1000.0);
        System.out.println("------------------------------------------------");

        double ratio = (double) serialTime / parallelTime;
        System.out.printf(" ⚡ 性能提升: %.2f 倍%n", ratio);
        System.out.println("################################################\n");
    }

}
package ljl.bilibili.minio.template;

import com.google.common.collect.HashMultimap;
import io.minio.*;
import io.minio.http.Method;
import io.minio.messages.Part;
import ljl.bilibili.enums.BusinessCode;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.minio.util.CustomMinioClient;
import ljl.bilibili.minio.util.MinioUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.io.InputStream;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Slf4j
@Component
public class MinioTemplate {

    @Autowired
    private MinioClient minioClient;
    @Autowired
    private CustomMinioClient customMinioClient;
    @Autowired
    private MinioProperties minioProperties;

    //初始化配置了的桶
    @PostConstruct
    public void init() {
        //获取桶
        List<String> bucketList = Arrays.asList(
                minioProperties.getBucket().getVideoSrc(),
                minioProperties.getBucket().getVideoHls(),
                minioProperties.getBucket().getCover(),
                minioProperties.getBucket().getBackground(),
                minioProperties.getBucket().getAvatar());
        for (String bucket : bucketList) {
            createBucketIfNotExist(bucket);
        }
    }

    // ======================================桶相关========================================

    /**
     * 创建桶
     *
     * @param bucketName 桶名
     */
    public void createBucketIfNotExist(String bucketName) {
        if (bucketName == null || bucketName.isEmpty()) return;

        MinioUtil.execute(() -> {
            if (!isBucketExist(bucketName)) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
            }
            log.info("初始化 MinIO Bucket 成功: {}", bucketName);
            return null;
        });
    }

    /**
     * 判断桶是否存在
     *
     * @param bucketName 桶名
     * @return true存在 false不存在
     */
    public Boolean isBucketExist(String bucketName) {
        return MinioUtil.execute(() ->
                minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build()));
    }

    /**
     * 删除桶
     *
     * @param bucketName 桶名
     */
    public void deleteBucket(String bucketName) {
        MinioUtil.execute(() -> {
                    minioClient.removeBucket(RemoveBucketArgs.builder().bucket(bucketName).build());
                    return null;
                }
        );
    }


    // ======================================对象相关========================================

    /**
     * 对象上传
     *
     * @param objectName  对象名
     * @param bucketName  桶名
     * @param stream      文件流
     * @param fileSize    文件大小（Bytes）
     * @param contentType 文件内容
     */
    public void uploadObject(String bucketName, String objectName, InputStream stream, Long fileSize, String contentType) {
        MinioUtil.execute(() -> {
            try (InputStream is = stream) {
                minioClient.putObject(
                        PutObjectArgs.builder().bucket(bucketName).object(objectName)
                                .stream(is, fileSize, -1)
                                .contentType(contentType)
                                .build());
            }
            return null;
        });
    }

    /**
     * 判断对象是否存在
     *
     * @param bucketName 桶名
     * @param objectName 对象名
     * @return 对象是否存在
     */
    public Boolean ObjectExist(String bucketName, String objectName) {
        return MinioUtil.doesObjectExist(() ->
                minioClient.statObject(StatObjectArgs.builder().bucket(bucketName).object(objectName).build()));
    }

    /**
     * 获取对象
     *
     * @param bucketName 桶名
     * @param objectName 对象名
     * @return 输入流
     */
    public InputStream getObject(String bucketName, String objectName) {
        return MinioUtil.execute(() ->
                minioClient.getObject(GetObjectArgs.builder().bucket(bucketName).object(objectName).build()));
    }

    /**
     * 删除对象
     *
     * @param bucketName 桶名
     * @param objectName 对象名
     */
    public void deleteObject(String bucketName, String objectName) {
        MinioUtil.execute(() -> {
            minioClient.removeObject(RemoveObjectArgs.builder().bucket(bucketName).object(objectName).build());
            return null;
        });
    }
    // ======================================分片上传相关========================================

    /**
     * 创建分片上传任务
     *
     * @param bucketName 存储桶名
     * @param objectName 存储对象名
     * @return 分片任务uploadId
     */
    public String initMultiPartUpload(String bucketName, String objectName, String contentType) {
        HashMultimap<String, String> headers = HashMultimap.create();
        headers.put("Content-Type", contentType);
        return MinioUtil.execute(() ->
                customMinioClient.createMultipartUploadAsync(
                        bucketName, null, objectName, headers, null
                ).get().result().uploadId()
        );
    }

    /**
     * 查询已上传的分片列表序号
     *
     * @param bucketName 存储桶名
     * @param objectName 存储文件名
     * @param uploadId   分片任务Id
     * @return 已上传的分片列表 (有序)
     */
    public List<Integer> listPartsByMultiPartUpload(String bucketName, String objectName, String uploadId) {
        return getListParts(bucketName, objectName, uploadId).stream()
                .map(Part::partNumber)
                .collect(Collectors.toList());
    }

    /**
     * 分片合并
     *
     * @param bucketName 存储同名
     * @param objectName 存储文件名
     * @param uploadId   分片任务id
     */
    public void completeMultiPartUpload(String bucketName, String objectName, String uploadId) {
        // 1. 获取服务器上的分片信息
        List<Part> partList = getListParts(bucketName, objectName, uploadId);

        // 【防御性编程】如果没有分片，直接抛业务异常，别发请求给 MinIO 了
        if (partList.isEmpty()) {
            throw new BusinessException(BusinessCode.FILE_NOT_FOUND, "未找到分片数据，合并失败");
        }

        // 2. 【核心修复】必须排序！否则 S3 会报错
        Part[] partsArray = partList.stream()
                .sorted(Comparator.comparingInt(Part::partNumber)) // 强制升序
                .toArray(Part[]::new);

        // 3. 调用合并 API
        // MinioUtil.execute 会处理异常，如果这行没抛错，说明一定成功了
        ObjectWriteResponse writeResponse = MinioUtil.execute(() ->
                customMinioClient.completeMultipartUploadAsync(
                        bucketName, null, objectName, uploadId, partsArray, null, null
                ).get()
        );

        // 4. 日志与后置处理
        if (writeResponse != null) {
            log.info("合并成功！ETag: {}, Location: {}/{}",
                    writeResponse.etag(), writeResponse.bucket(), writeResponse.object());
        }
    }

    /**
     * 取消分片任务(minio自动清理分片)
     *
     * @param bucketName 存储桶名
     * @param objectName 存储文件名
     * @param uploadId   分片任务Id
     * @return 分片任务Id
     */
    public String cancelMultiPartUpload(String bucketName, String objectName, String uploadId) {
        return MinioUtil.execute(() ->
                customMinioClient.cancelMultipartUpload(
                        bucketName, null, objectName, uploadId, null, null));
    }

    /**
     * 获取已上传分片(Part)
     *
     * @param bucketName 桶名
     * @param objectName 对象名
     * @param uploadId   分片任务id
     * @return 分片列表（Part）
     */
    public List<Part> getListParts(String bucketName, String objectName, String uploadId) {
        // 1. 初始化结果集
        List<Part> allParts = new ArrayList<>();

        int maxParts = 1000;
        int partNumberMarker = 0;
        boolean isTruncated;

        do {
            // 解决 Lambda 变量必须 final 的问题
            final int tempMarker = partNumberMarker;

            // 2. 调用 MinIO 接口
            ListPartsResponse response = MinioUtil.execute(() ->
                    customMinioClient.listPartsAsync(
                                    bucketName, null, objectName, maxParts, tempMarker, uploadId, null, null)
                            .get()
            );

            // 3. 防御性检查 (防止 MinioUtil 返回 null)
            if (response == null || response.result() == null) {
                // 如果某次查询失败且没抛异常，直接中断循环，返回已查到的部分或空
                break;
            }

            List<Part> parts = response.result().partList();

            // 4. 收集分片号 (MinIO 返回的 parts 本身就是有序的，无需 sort)
            if (parts != null && !parts.isEmpty()) {
                allParts.addAll(parts);
                // 5. 更新游标：取当前页最后一个分片号
                partNumberMarker = parts.get(parts.size() - 1).partNumber();
            }
            // 6. 检查是否还有下一页
            isTruncated = response.result().isTruncated();
        } while (isTruncated);
        return allParts;
    }

    /**
     * 生成分片上传的预签名 URL
     * 前端拿到这个 URL 后，使用 PUT 方法直接上传二进制数据
     *
     * @param bucketName 存储桶
     * @param objectName 文件路径 (如 video/2023/12/12/md5.mp4)
     * @param uploadId   初始化任务时拿到的 uploadId
     * @param partNumber 当前是第几片 (从 1 开始)
     * @return 带签名的 URL 字符串
     */
    public String getPresignedPartUrl(String bucketName, String objectName, String uploadId, int partNumber) {
        // 1. 关键步骤：构造查询参数
        Map<String, String> queryParams = new HashMap<>();
        queryParams.put("uploadId", uploadId);
        queryParams.put("partNumber", String.valueOf(partNumber));

        // 2. 生成 URL
        return MinioUtil.execute(() -> customMinioClient.getPresignedObjectUrl(
                GetPresignedObjectUrlArgs.builder()
                        .method(Method.PUT) // ⚠️ 必须是 PUT，因为上传分片是写操作
                        .bucket(bucketName)
                        .object(objectName)
                        .expiry(1, TimeUnit.HOURS) // URL 有效期，比如 1 小时
                        .extraQueryParams(queryParams) // ⚠️ 把 uploadId 和 partNumber 塞进去
                        .build()
        ));
    }

    /**
     * 生成分片上传的预签名 URL
     * 前端拿到这个 URL 后，使用 PUT 方法直接上传二进制数据
     *
     * @param bucketName 存储桶
     * @param objectName 文件路径 (如 video/2023/12/12/md5.mp4)
     * @return 带签名的 URL 字符串
     */
    public String getPresignedUrl(String bucketName, String objectName) {
        return MinioUtil.execute(() -> customMinioClient.getPresignedObjectUrl(
                GetPresignedObjectUrlArgs.builder()
                        .method(Method.PUT) // ⚠️ 必须是 PUT，因为上传分片是写操作
                        .bucket(bucketName)
                        .object(objectName)
                        .expiry(10, TimeUnit.MINUTES) // URL 有效期，比如 1 小时
                        .build()
        ));
    }
}

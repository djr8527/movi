package ljl.bilibili.minio.util;

import io.minio.errors.ErrorResponseException;
import io.minio.errors.InsufficientDataException;
import io.minio.errors.InternalException;
import io.minio.errors.XmlParserException;
import ljl.bilibili.enums.BusinessCode;
import ljl.bilibili.enums.SystemCode;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.exception.SystemException;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.ExecutionException;

@Slf4j
public class MinioUtil {

    /**
     * 万能执行器：处理所有 MinIO 异常并转换为业务/系统异常
     *
     * @param function 具体的 MinIO 操作逻辑 (Lambda 表达式)
     * @param <T>      返回类型
     * @return 操作结果
     */
    public static <T> T execute(MinioFunction<T> function){
        try {
            return function.apply();
        } catch (ExecutionException e) {
            handleExecutionException(e);//拆包处理
            return null;
        } catch (InterruptedException e){
            Thread.currentThread().interrupt();
            throw new SystemException(SystemCode.MINIO_SYSTEM_ERROR, e);
        }catch (InsufficientDataException | IOException | NoSuchAlgorithmException |
                InvalidKeyException | XmlParserException | InternalException e) {
            // 记录详细堆栈，报警
            log.error("MinIO SDK 客户端/环境异常", e);
            // 告诉前端：系统繁忙 (不要告诉用户是因为 InvalidKey)
            throw new SystemException(SystemCode.MINIO_CONNECT_FAIL, e);
        }

        catch (Exception e){
            log.error("MinIO 操作失败", e);
            throw new SystemException(SystemCode.MINIO_SYSTEM_ERROR, e);
        }
    }

    /**
     * 专门用于判断对象是否存在 (吞掉 NoSuchKey 异常)
     */
    public static boolean doesObjectExist(MinioFunction<Object> function) {
        try {
            function.apply();
            return true; // 没报错，说明存在
        } catch (ExecutionException e) {
            // 拆包
            Throwable cause = e.getCause();
            if (cause instanceof ErrorResponseException) {
                String code = ((ErrorResponseException) cause).errorResponse().code();
                // 🌟 核心逻辑：只有 NoSuchKey 才返回 false，其他错误照样抛出
                if ("NoSuchKey".equals(code)) {
                    return false;
                }
            }
            // 其他异常，复用你现有的处理逻辑抛出系统异常
            handleExecutionException(e);
        } catch (Exception e) {
            // 处理其他非 ExecutionException (比如 InterruptedException)
            throw new SystemException(SystemCode.MINIO_SYSTEM_ERROR, e);
        }
        return false;
    }

    /**
     * 专门拆解 ExecutionException
     */
    private static void handleExecutionException(ExecutionException e) {
        Throwable cause = e.getCause();

        // A. 真正的业务逻辑错误 (S3 协议错误)
        if (cause instanceof ErrorResponseException) {
            ErrorResponseException s3Error = (ErrorResponseException) cause;
            String code = s3Error.errorResponse().code();

            // 将特定的 S3 错误转换为 BusinessException
            if ("NoSuchBucket".equals(code)) {
                throw new BusinessException(BusinessCode.BUCKET_NOT_EXIST, "存储桶不存在");
            }
            if ("NoSuchKey".equals(code)) {
                throw new BusinessException(BusinessCode.FILE_NOT_FOUND, "文件不存在");
            }
            // 其他 S3 错误转为系统异常
            throw new SystemException(SystemCode.MINIO_SYSTEM_ERROR, s3Error);
        }

        // B. 网络错误
        if (cause instanceof IOException) {
            throw new SystemException(SystemCode.MINIO_CONNECT_FAIL, cause);
        }

        // C. 兜底
        throw new SystemException(SystemCode.MINIO_SYSTEM_ERROR, cause);
    }
}

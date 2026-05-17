package ljl.bilibili.minio.util;

/**
 * 自定义抛出异常的函数式接口
 * @param <T>
 */
@FunctionalInterface
public interface MinioFunction<T> {
    T apply() throws Exception;
}

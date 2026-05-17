package ljl.bilibili.util;

import ljl.bilibili.properties.IdSaltProperties;
import org.hashids.Hashids;
import org.springframework.stereotype.Component;


import javax.annotation.PostConstruct;
import javax.annotation.Resource;

@Component
public class IdUtil {

    @Resource
    private IdSaltProperties properties;

    // 使用 volatile 保证多线程可见性
    private static volatile Hashids hashids;

    /**
     * 设置为 private，由 Spring 容器自动调用
     * 去掉了冗余的加锁，因为 Spring 保证初始化过程是线程安全的
     */
    @PostConstruct
    private void init() {
        if (hashids == null) {
            hashids = new Hashids(
                    properties.getSecret(),
                    properties.getMinLength(),
                    "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ123456789");
        }
    }

    public static String encode(Long id) {
        // 增加安全校验
        if (id == null || hashids == null) {
            return null;
        }
        return hashids.encodeHex(Long.toHexString(id));
    }

    public static Long decode(String uid) {
        // 增加安全校验
        if (uid == null || uid.isEmpty() || hashids == null) {
            return null;
        }
        try {
            String hex = hashids.decodeHex(uid);
            return hex.isEmpty() ? null : Long.parseLong(hex, 16);
        } catch (Exception e) {
            // 解析失败（比如格式完全不对）时返回 null
            return null;
        }
    }
}

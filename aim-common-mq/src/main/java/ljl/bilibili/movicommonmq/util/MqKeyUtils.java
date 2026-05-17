package ljl.bilibili.movicommonmq.util;

import cn.hutool.core.util.RandomUtil;

public class MqKeyUtils {

    /**
     * 生成统计同步的唯一防重 Key
     * 格式：stats:{bizType}:{userId}:{timestamp}:{random}
     */
    public static String generateStatsKey(String bizType, Long userId) {
        // 1. 获取当前毫秒时间戳的 36 进制，缩短长度
        String timestamp = Long.toString(System.currentTimeMillis(), 36);

        // 2. 获取 4 位随机字符串
        String random = RandomUtil.randomString(4);

        // 3. 拼接
        return String.format("stats:%s:%d:%s:%s",
                bizType,
                userId,
                timestamp,
                random);
    }
}

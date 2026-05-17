package ljl.bilibili.util;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * 日期时间转换工具类 (基于 Java 8 Time API)
 * 专门处理 LocalDateTime 与 时间戳(Long/Double) 的转换
 */
public class DateTimeUtils {

    /**
     * 设定时区：东八区 (北京时间)
     * 如果你的业务涉及全球多时区，建议这里从配置文件读取，或者使用 ZoneId.systemDefault()
     */
    private static final ZoneId ZONE_ID = ZoneId.of("+8");
    private static final ZoneOffset ZONE_OFFSET = ZoneOffset.of("+8");

    /**
     * 私有构造，防止实例化
     */
    private DateTimeUtils() {}

    /**
     * 1. LocalDateTime -> Long (毫秒时间戳)
     * 场景：存入 Redis ZSet Score 时，或者存入 DB 时
     */
    public static Long toEpochMilli(LocalDateTime localDateTime) {
        if (localDateTime == null) {
            return null;
        }
        return localDateTime.toInstant(ZONE_OFFSET).toEpochMilli();
    }

    /**
     * 2. Long (毫秒时间戳) -> LocalDateTime
     * 场景：从 DB 读取时间戳转实体，或者常规转换
     */
    public static LocalDateTime fromEpochMilli(Long timestamp) {
        if (timestamp == null) {
            return null;
        }
        return Instant.ofEpochMilli(timestamp)
                .atZone(ZONE_ID)
                .toLocalDateTime();
    }

    /**
     * 3. Double (Redis Score) -> LocalDateTime
     * 场景：专门用于 Redis ZSet 取出 Score 后的转换
     * 因为 Redis ZSet 的 Score 是 Double 类型
     */
    public static LocalDateTime fromScore(Double score) {
        if (score == null) {
            return null;
        }
        // 转成 Long 再转换，丢失小数部分(微秒)通常对业务无影响
        return fromEpochMilli(score.longValue());
    }
}

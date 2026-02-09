package ljl.bilibili.movivideointeract.util;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 评论热度计算工具类 (Based on Java 8 Time API)
 * <p>
 * 纯数学计算，无状态，线程安全。
 * </p>
 */
public class CommentScoreUtil {

    // 防止实例化
    private CommentScoreUtil() {}

    /**
     * 策略一：线性加权法 (Linear Weighted Strategy)
     *
     * @param likeCount    点赞数
     * @param replyCount   回复数
     * @param createTime   发布时间 (LocalDateTime)
     * @param likeWeight   点赞权重
     * @param replyWeight  回复权重
     * @return 热度分
     */
    public static double calculateLinearScore(long likeCount,
                                              long replyCount,
                                              LocalDateTime createTime,
                                              double likeWeight,
                                              double replyWeight) {
        // 1. 基础互动分
        double interactionScore = (likeCount * likeWeight) + (replyCount * replyWeight);

        // 2. 时间分计算
        long hoursDiff = getHoursFromNow(createTime);

        // 分母加 2.0 是为了防止除以 0，以及避免刚发布时分数无穷大
        double timeScore = 1000.0 / (hoursDiff + 2.0);

        return interactionScore + timeScore;
    }

    /**
     * 策略二：重力衰减法 (Hacker News Gravity Algorithm) —— 🌟 推荐
     * 公式：Score = (P - 1) / (T + 2)^G
     *
     * @param likeCount  点赞数
     * @param replyCount 回复数
     * @param createTime 发布时间 (LocalDateTime)
     * @param gravity    重力因子 (1.5 ~ 1.8)
     * @return 热度分
     */
    public static double calculateGravityScore(long likeCount,
                                               long replyCount,
                                               LocalDateTime createTime,
                                               double gravity) {
        // 1. 基础分 (P)：这里给予回复更高的权重 (例如 2倍)
        double baseScore = (likeCount * 1.0) + (replyCount * 2.0) + 1.0;

        // 2. 时间差 (T)
        long hoursDiff = getHoursFromNow(createTime);

        // 3. 应用重力公式
        return baseScore / Math.pow((hoursDiff + 2.0), gravity);
    }

    // --- 内部辅助方法 ---

    /**
     * 计算指定时间距离当前有多少小时
     * 使用 Java 8 Duration API，代码更可读
     */
    private static long getHoursFromNow(LocalDateTime createTime) {
        if (createTime == null) {
            return 10000; // 如果时间为空，视为很久以前，让分数极低
        }

        LocalDateTime now = LocalDateTime.now();

        // 防御性编程：如果 createTime 在未来（可能是服务器时钟不同步），视为 0 小时
        if (createTime.isAfter(now)) {
            return 0;
        }

        // 计算小时差 (自动处理天数跨越)
        return Duration.between(createTime, now).toHours();
    }
}
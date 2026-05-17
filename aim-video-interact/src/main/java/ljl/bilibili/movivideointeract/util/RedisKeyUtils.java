package ljl.bilibili.movivideointeract.util;

import cn.hutool.core.util.RandomUtil;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;

/**
 * Redis Key 统一管理工具类
 * <p>
 * 管理视频互动服务中所有的 Redis Key 命名规范和过期时间配置
 * 所有 Key 添加随机波动防止缓存雪崩
 * </p>
 *
 * <h3>Key 命名规范：</h3>
 * <ul>
 *   <li>interaction: - 互动相关前缀</li>
 *   <li>userInfo: - 用户信息前缀</li>
 *   <li>videoInfo: - 视频信息前缀</li>
 * </ul>
 *
 * <h3>模块划分：</h3>
 * <ul>
 *   <li>用户信息 - 用户基础信息缓存（与 MirrorUserInfo 一致：昵称、头像、简介，String，不含 updateTime）</li>
 *   <li>视频信息 - 视频基础信息缓存（MirrorVideoInfo，String，不含 updateTime）</li>
 *   <li>统计数据 - 点赞数、播放数、评论数等计数缓存</li>
 *   <li>状态数据 - 点赞状态、收藏状态等用户行为状态</li>
 *   <li>评论排行 - 热门评论、最新评论排行榜</li>
 *   <li>点赞记录 - 用户最近点赞列表</li>
 *   <li>播放记录 - 防刷限流、历史记录</li>
 * </ul>
 */
public class RedisKeyUtils {

    // ================================================================================
    // 一、基础前缀定义
    // ================================================================================

    /** 互动模块统一前缀 */
    private static final String INTERACTION_PREFIX = "interaction:";

    /** 用户信息模块前缀 */
    private static final String USER_PREFIX = "userInfo:";

    /** 随机波动范围（秒），用于防止缓存雪崩 */
    private static final long RANDOM_RANGE = 300L; // 5分钟

    // ================================================================================
    // 二、用户信息模块
    // Key 格式: userInfo:basic:information:{userId}
    // 类型: String（序列化整条用户信息，如 JSON）
    // 用途: 缓存用户基础信息（与 MirrorUserInfo 一致：昵称、头像、简介，不含 updateTime）
    // ================================================================================

    /** 用户基础信息 Key 前缀 */
    private static final String KEY_PREFIX_USERINFO = USER_PREFIX + "basic:information:";

    /** 用户基础信息过期时间: 7天 */
    private static final long TTL_USER_INFO = 7 * 24 * 60 * 60L;
    private static final long TTL_USER_INFO_SHORT =  5 * 60L;


    // ================================================================================
    // 三、视频信息模块
    // Key 格式: videoInfo:basic:information:{videoId}
    // 类型: String（序列化整条视频信息，如 JSON）
    // 用途: 缓存视频基础信息（MirrorVideoInfo，不含 updateTime）
    // ================================================================================

    /** 视频信息模块前缀 */
    private static final String VIDEO_PREFIX = "videoInfo:";

    /** 视频基础信息 Key 前缀 */
    private static final String KEY_PREFIX_VIDEO_INFO = VIDEO_PREFIX + "basic:information:";

    /** 视频基础信息过期时间: 7天 */
    private static final long TTL_VIDEO_INFO = 7 * 24 * 60 * 60L;

    // ================================================================================
    // 四、统计数据模块
    // 用途: 存储视频/评论/用户的各项统计数据（点赞数、播放数、评论数等）
    // ================================================================================

    /**
     * 增量缓存 Key 前缀
     * Key 格式: interaction:stats:inc:{bizType}:{bizId}
     * 类型: Hash
     * Field: 操作类型（like/play/comment 等）
     * Value: 增量值
     */
    private static final String KEY_PREFIX_STATS_INC = INTERACTION_PREFIX + "stats:inc:";

    /**
     * 全量缓存 Key 前缀
     * Key 格式: interaction:stats:view:{bizType}:{bizId}
     * 类型: Hash
     * Field: 操作类型（like/play/comment 等）
     * Value: 总数值
     */
    private static final String KEY_PREFIX_STATS_VIEW = INTERACTION_PREFIX + "stats:view:";

    /**
     * 脏数据标记 Key 前缀
     * Key 格式: interaction:stats:dirty:{bizType}
     * 类型: ZSet
     * Member: bizId
     * Score: 时间戳
     * 用途: 标记需要同步到数据库的脏数据
     */
    private static final String KEY_PREFIX_STATS_DIRTY = INTERACTION_PREFIX + "stats:dirty:";

    /** 统计数据逻辑过期时间: 1天，24h 后数据自动纠正 */
    private static final long TTL_STATS_VIEW_LOGICAL = 24 * 60 * 60L;

    /** 统计数据物理过期时间: 30天，冷数据自动回收 */
    private static final long TTL_STATS_VIEW_PHYSICS = 30 * 24 * 60 * 60L;

    // ================================================================================
    // 五、状态数据模块
    // Key 格式: interaction:status:{opType}:{userId}
    // 类型: Hash
    // Field: {bizType}:{bizId}
    // Value: 状态值
    // 用途: 存储用户的点赞状态、收藏状态等行为状态
    // ================================================================================

    /** 状态数据 Key 前缀 */
    private static final String KEY_PREFIX_STATUS = INTERACTION_PREFIX + "status:";

    /** 状态数据过期时间: 7天 */
    private static final long TTL_STATUS = 7 * 24 * 60 * 60L;

    // ================================================================================
    // 六、评论排行榜模块
    // 类型: ZSet
    // Member: 评论ID
    // Score: 热度分/时间戳
    // ================================================================================

    /** 一级评论热门排行 Key 前缀，格式: interaction:comment:top:hot:{videoId} */
    private static final String KEY_PREFIX_TOP_HOT_COMMENT = INTERACTION_PREFIX + "comment:top:hot:";

    /** 一级评论最新排行 Key 前缀，格式: interaction:comment:top:latest:{videoId} */
    private static final String KEY_PREFIX_TOP_LATEST_COMMENT = INTERACTION_PREFIX + "comment:top:latest:";

    /** 二级评论热门排行 Key 前缀，格式: interaction:comment:sub:hot:{topId} */
    private static final String KEY_PREFIX_SUB_HOT_COMMENT = INTERACTION_PREFIX + "comment:sub:hot:";

    /** 二级评论最新排行 Key 前缀，格式: interaction:comment:sub:latest:{topId} */
    private static final String KEY_PREFIX_SUB_LATEST_COMMENT = INTERACTION_PREFIX + "comment:sub:latest:";

    /** 一级评论热门影子榜 Key 前缀（用于异步重建） */
    private static final String KEY_PREFIX_TOP_SHADOW_HOT_COMMENT = INTERACTION_PREFIX + "comment:shadow:top:hot:";

    /** 二级评论热门影子榜 Key 前缀（用于异步重建） */
    private static final String KEY_PREFIX_SUB_SHADOW_HOT_COMMENT = INTERACTION_PREFIX + "comment:shadow:sub:hot:";

    /** 评论榜物理过期时间: 7天 */
    private static final long TTL_COMMENT_PHYSICS = 7 * 24 * 60 * 60L;

    /** 评论榜逻辑过期时间: 5分钟 */
    private static final long TTL_COMMENT_LOGICAL = 5 * 60L;

    /** 评论榜轻量过期时间: 5分钟 */
    private static final long TTL_COMMENT_LITE = 5 * 60L;

    // ================================================================================
    // 七、点赞记录模块
    // Key 格式: interaction:user_recent_likes:{userId}
    // 类型: ZSet
    // Member: {bizType}:{bizId}
    // Score: 点赞时间戳
    // 用途: 存储用户最近点赞列表
    // ================================================================================

    /** 用户最近点赞 Key 前缀 */
    private static final String KEY_PREFIX_USER_RECENT_LIKES = INTERACTION_PREFIX + "user_recent_likes:";

    /** 最近点赞缓存条数上限: 100条 */
    private static final int RECENT_LIKE_CACHE_LIMIT = 100;

    /** 最近点赞过期时间: 7天 */
    private static final long TTL_RECENT_LIKE = 7 * 24 * 60 * 60L;

    // ================================================================================
    // 八、播放记录模块
    // 包含: 防刷限流、历史记录
    // ================================================================================

    /**
     * 播放防刷限流 Key 前缀
     * Key 格式: interaction:view:limit:{userId/IP}:{videoId}
     * 类型: String
     * Value: 1
     * 用途: 同一用户/IP 对同一视频 6h 内仅计 1 次播放量
     */
    private static final String KEY_PREFIX_VIEW_LIMIT = INTERACTION_PREFIX + "view:limit:";

    /** 防刷限流过期时间: 6小时 */
    private static final long TTL_VIEW_LIMIT = 6 * 60 * 60L;

    /**
     * 用户历史记录 Key 前缀
     * Key 格式: interaction:history:video:{userId}
     * 类型: ZSet
     * Member: videoId
     * Score: 观看时间戳（毫秒）
     * 用途: 缓存用户最近观看历史
     */
    private static final String KEY_PREFIX_HISTORY_VIDEO = INTERACTION_PREFIX + "history:video:";
    private static final String KEY_PREFIX_PLAY_PROGRESS = INTERACTION_PREFIX + "play:progress:";

    /** 历史记录过期时间: 7天 */
    private static final long TTL_HISTORY = 7 * 24 * 60 * 60L;
    /** 播放记录进度过期时间: 7天 */
    private static final long TTL_PROGRESS = 7 * 24 * 60 * 60L;

    /** 历史记录缓存条数上限: 100条 */
    private static final int HISTORY_CACHE_LIMIT = 100;

    // ================================================================================
    // 方法区 - 用户信息模块
    // ================================================================================

    /**
     * 获取用户基础信息 Key
     *
     * @param userId 用户ID
     * @return Key: userInfo:basic:information:{userId}
     */
    public static String getKeyUserInfo(Long userId) {
        return KEY_PREFIX_USERINFO + userId;
    }

    /**
     * 获取用户基础信息过期时间（秒）
     * <p>7天 + 随机波动</p>
     *
     * @return TTL（秒）
     */
    public static Long getExpireTimeUserInfo() {
        return TTL_USER_INFO + RandomUtil.randomLong(0, RANDOM_RANGE);
    }

    /**
     * 获取用户基础信息过期时间（秒）
     * <p>短期 + 随机波动</p>
     *
     * @return TTL（秒）
     */
    public static Long getExpireTimeUserInfoShortTime() {
        return TTL_USER_INFO_SHORT + RandomUtil.randomLong(0, RANDOM_RANGE);
    }

    // ================================================================================
    // 方法区 - 视频信息模块
    // ================================================================================

    /**
     * 获取视频基础信息 Key
     *
     * @param videoId 视频ID
     * @return Key: videoInfo:basic:information:{videoId}
     */
    public static String getKeyVideoInfo(Long videoId) {
        return KEY_PREFIX_VIDEO_INFO + videoId;
    }

    /**
     * 获取视频基础信息过期时间（秒）
     * <p>7天 + 随机波动</p>
     *
     * @return TTL（秒）
     */
    public static Long getExpireTimeVideoInfo() {
        return TTL_VIDEO_INFO + RandomUtil.randomLong(0, RANDOM_RANGE);
    }

    // ================================================================================
    // 方法区 - 统计数据模块
    // ================================================================================

    /**
     * 获取增量缓存 Key
     * <p>用于存储待同步的增量数据</p>
     *
     * @param bizType 业务类型（视频/评论/用户等）
     * @param bizId   业务ID
     * @return Key: interaction:stats:inc:{bizType}:{bizId}
     */
    public static String getKeyStatsInc(BizContentType bizType, Long bizId) {
        return KEY_PREFIX_STATS_INC + bizType.getDesc() + ":" + bizId;
    }

    /**
     * 获取全量缓存 Key
     * <p>用于存储统计数据的全量快照</p>
     *
     * @param bizType 业务类型（视频/评论/用户等）
     * @param bizId   业务ID
     * @return Key: interaction:stats:view:{bizType}:{bizId}
     */
    public static String getKeyStatsView(BizContentType bizType, Long bizId) {
        return KEY_PREFIX_STATS_VIEW + bizType.getDesc() + ":" + bizId;
    }

    /**
     * 获取脏数据标记 Key
     * <p>用于标记需要同步到数据库的业务ID</p>
     *
     * @param bizType 业务类型
     * @return Key: interaction:stats:dirty:{bizType}
     */
    public static String getKeyStatsDirty(BizContentType bizType) {
        return KEY_PREFIX_STATS_DIRTY + bizType.getDesc();
    }

    /**
     * 获取统计数据 Hash 的 Field
     *
     * @param type 操作类型（点赞/播放/评论等）
     * @return Field: like/play/comment 等
     */
    public static String getFieldStats(InteractOperationType type) {
        return type.getDesc();
    }

    /**
     * 获取统计数据物理过期时间（秒）
     * <p>30天 + 随机波动，用于冷数据自动回收</p>
     *
     * @return TTL（秒）
     */
    public static Long getExpireTimeStatsViewPhysics() {
        return TTL_STATS_VIEW_PHYSICS + RandomUtil.randomLong(0, RANDOM_RANGE);
    }

    /**
     * 获取统计数据逻辑过期时间（毫秒）
     * <p>1天 + 随机波动，用于数据自动纠正</p>
     *
     * @return TTL（毫秒）
     */
    public static Long getExpireTimeStatsViewLogic() {
        return 1000 * (TTL_STATS_VIEW_LOGICAL + RandomUtil.randomLong(0, RANDOM_RANGE));
    }

    // ================================================================================
    // 方法区 - 状态数据模块
    // ================================================================================

    /**
     * 获取状态数据 Key
     * <p>用于存储用户的点赞状态、收藏状态等</p>
     *
     * @param operationType 操作类型（点赞/收藏等）
     * @param userId        用户ID
     * @return Key: interaction:status:{opType}:{userId}
     */
    public static String getKeyStatus(InteractOperationType operationType, Long userId) {
        return KEY_PREFIX_STATUS + operationType.getDesc() + ":" + userId;
    }

    /**
     * 获取状态数据 Hash 的 Field
     *
     * @param bizType 业务类型
     * @param bizId   业务ID
     * @return Field: {bizType}:{bizId}
     */
    public static String getFieldStatus(BizContentType bizType, Long bizId) {
        return bizType.getDesc() + ":" + bizId;
    }

    /**
     * 获取状态数据过期时间（秒）
     * <p>7天 + 随机波动</p>
     *
     * @return TTL（秒）
     */
    public static Long getExpireTimeStatus() {
        return TTL_STATUS + RandomUtil.randomLong(0, RANDOM_RANGE);
    }

    // ================================================================================
    // 方法区 - 评论排行榜模块
    // ================================================================================

    /**
     * 获取一级评论热门排行 Key
     *
     * @param bizId 业务ID（视频ID等）
     * @return Key: interaction:comment:top:hot:{bizId}
     */
    public static String getKeyTopHotComment(Long bizId) {
        return KEY_PREFIX_TOP_HOT_COMMENT + bizId;
    }

    /**
     * 获取一级评论最新排行 Key
     *
     * @param bizId 业务ID（视频ID等）
     * @return Key: interaction:comment:top:latest:{bizId}
     */
    public static String getKeyTopLatestComment(Long bizId) {
        return KEY_PREFIX_TOP_LATEST_COMMENT + bizId;
    }

    /**
     * 获取二级评论热门排行 Key
     *
     * @param bizId 父评论ID
     * @return Key: interaction:comment:sub:hot:{parentId}
     */
    public static String getKeySubHotComment(Long bizId) {
        return KEY_PREFIX_SUB_HOT_COMMENT + bizId;
    }

    /**
     * 获取二级评论最新排行 Key
     *
     * @param bizId 父评论ID
     * @return Key: interaction:comment:sub:latest:{parentId}
     */
    public static String getKeySubLatestComment(Long bizId) {
        return KEY_PREFIX_SUB_LATEST_COMMENT + bizId;
    }

    /**
     * 获取一级评论热门影子榜 Key
     * <p>用于异步重建时的临时存储</p>
     *
     * @param bizId 业务ID
     * @return Key: interaction:comment:shadow:top:hot:{bizId}
     */
    public static String getKeyTopShadowHotComment(Long bizId) {
        return KEY_PREFIX_TOP_SHADOW_HOT_COMMENT + bizId;
    }

    /**
     * 获取二级评论热门影子榜 Key
     * <p>用于异步重建时的临时存储</p>
     *
     * @param bizId 父评论ID
     * @return Key: interaction:comment:shadow:sub:hot:{bizId}
     */
    public static String getKeySubShadowHotComment(Long bizId) {
        return KEY_PREFIX_SUB_SHADOW_HOT_COMMENT + bizId;
    }

    /**
     * 获取评论榜逻辑过期时间（毫秒时间戳）
     * <p>当前时间 + 5分钟 + 随机波动</p>
     *
     * @return 过期时间戳（毫秒）
     */
    public static long getTtlCommentLogical() {
        return System.currentTimeMillis() + 1000 * (TTL_COMMENT_LOGICAL + RandomUtil.randomLong(0, RANDOM_RANGE));
    }

    /**
     * 获取评论榜轻量过期时间（秒）
     * <p>5分钟 + 随机波动</p>
     *
     * @return TTL（秒）
     */
    public static long getTtlCommentLite() {
        return TTL_COMMENT_LITE + RandomUtil.randomLong(0, RANDOM_RANGE);
    }

    /**
     * 获取评论榜物理过期时间（秒）
     * <p>7天 + 随机波动</p>
     *
     * @return TTL（秒）
     */
    public static long getTtlCommentPhysics() {
        return TTL_COMMENT_PHYSICS + RandomUtil.randomLong(0, RANDOM_RANGE);
    }

    // ================================================================================
    // 方法区 - 点赞记录模块
    // ================================================================================

    /**
     * 获取用户最近点赞 Key
     *
     * @param userId 用户ID
     * @return Key: interaction:user_recent_likes:{userId}
     */
    public static String getKeyRecentLike(Long userId) {
        return KEY_PREFIX_USER_RECENT_LIKES + userId;
    }

    /**
     * 获取最近点赞过期时间（秒）
     * <p>7天 + 随机波动</p>
     *
     * @return TTL（秒）
     */
    public static Long getExpireTimeRecentLike() {
        return TTL_RECENT_LIKE + RandomUtil.randomLong(0, RANDOM_RANGE);
    }

    /**
     * 获取最近点赞缓存条数上限
     *
     * @return 上限值: 100
     */
    public static int getRecentLikeCacheLimit() {
        return RECENT_LIKE_CACHE_LIMIT;
    }

    // ================================================================================
    // 方法区 - 播放记录模块
    // ================================================================================

    /**
     * 获取播放防刷限流 Key
     * <p>用于同一用户/IP 在同一视频 6h 内仅计 1 次播放量</p>
     *
     * @param identifier 用户ID 或 客户端IP
     * @param videoId    视频ID
     * @return Key: interaction:view:limit:{identifier}:{videoId}
     */
    public static String getKeyViewLimit(String identifier, Long videoId) {
        return KEY_PREFIX_VIEW_LIMIT + identifier + ":" + videoId;
    }

    /**
     * 获取播放防刷限流 Key（用户ID版本）
     *
     * @param userId  用户ID
     * @param videoId 视频ID
     * @return Key: interaction:view:limit:{userId}:{videoId}
     */
    public static String getKeyViewLimit(Long userId, Long videoId) {
        return KEY_PREFIX_VIEW_LIMIT + userId + ":" + videoId;
    }

    /**
     * 获取播放防刷限流过期时间（秒）
     * <p>6小时 + 随机波动</p>
     *
     * @return TTL（秒）
     */
    public static long getExpireTimeViewLimit() {
        return TTL_VIEW_LIMIT + RandomUtil.randomLong(0, RANDOM_RANGE);
    }

    /**
     * 获取用户历史记录 Key
     * <p>ZSet 结构，Member 为 videoId，Score 为时间戳</p>
     *
     * @param userId 用户ID
     * @return Key: interaction:history:video:{userId}
     */
    public static String getKeyHistoryVideo(Long userId) {
        return KEY_PREFIX_HISTORY_VIDEO + userId;
    }

    /**
     * 获取用户播放进度 Key
     * <p>hash 结构，field 为 videoId，value 为播放进度</p>
     *
     * @param userId 用户ID
     * @return Key: interaction:history:video:{userId}
     */
    public static String getKeyPlayProgress(Long userId) {
        return KEY_PREFIX_PLAY_PROGRESS + userId;
    }

    /**
     * 获取用户播放进度 field
     * <p>hash 结构，field 为 videoId，value 为播放进度</p>
     *
     * @param videoId 视频ID
     * @return Key: interaction:history:video:{userId} field:videoId value:progress
     */
    public static String getFieldPlayProgress(Long videoId) {
        return videoId.toString();
    }

    /**
     * 获取历史记录过期时间（秒）
     * <p>7天 + 随机波动</p>
     *
     * @return TTL（秒）
     */
    public static long getExpireTimeHistory() {
        return TTL_HISTORY + RandomUtil.randomLong(0, RANDOM_RANGE);
    }
    /**
     * 获取播放进度过期时间（秒）
     * <p>7天 + 随机波动</p>
     *
     * @return TTL（秒）
     */
    public static long getExpireTimeProgress() {
        return TTL_PROGRESS + RandomUtil.randomLong(0, RANDOM_RANGE);
    }

    /**
     * 获取历史记录缓存条数上限
     *
     * @return 上限值: 100
     */
    public static int getHistoryCacheLimit() {
        return HISTORY_CACHE_LIMIT;
    }
}

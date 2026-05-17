package ljl.bilibili.search.constant;

public class RedisKeyConstant {
    /** 视频统计数据 Hash：video:stats:{videoId} → {playCount, likeCount, ...} */
    public static final String VIDEO_STATS_PREFIX="search:video:stats:";
    /** 视频上次统计快照（用于增量计算排行榜差值） */
    public static final String VIDEO_LAST_STATS_PREFIX="search:video:last_stats:";
    /** 排行榜 ZSet：ranking:{period}:{dateKey} */
    public static final String RANKING_PREFIX = "search:ranking:";
    /** 搜索历史（用户维度，可选） */
    public static final String SEARCH_HISTORY="search:history:";
}

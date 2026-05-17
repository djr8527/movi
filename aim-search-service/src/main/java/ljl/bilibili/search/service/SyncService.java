package ljl.bilibili.search.service;

public interface SyncService {

    /**
     * 全量同步所有视频到 ES + 初始化 Redis stats
     */
    String syncAllVideos();

    /**
     * 全量同步所有用户到 ES
     */
    String syncAllUsers();

    /**
     * 初始化排行榜（基于当前 Redis stats 数据）
     */
    String initRanking();
}

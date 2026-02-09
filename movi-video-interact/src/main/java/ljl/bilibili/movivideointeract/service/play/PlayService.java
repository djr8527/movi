package ljl.bilibili.movivideointeract.service.play;

import ljl.bilibili.movivideointeract.entity.play.VideoHistory;
import ljl.bilibili.movivideointeract.model.message.HistoryDelMessage;
import ljl.bilibili.movivideointeract.model.message.HistoryMessage;
import ljl.bilibili.movivideointeract.model.response.play.*;
import ljl.bilibili.util.PageResult;

import java.util.List;

/**
 * 播放相关服务接口
 */
public interface PlayService {

    // ==================== 播放上报 ====================

    /**
     * 上报播放
     * 
     * @param userId    用户ID（可为null，表示未登录用户）
     * @param clientIp  客户端IP（用于未登录用户的防刷）
     * @param videoId   视频ID
     * @param progress  观看进度（秒），可为null
     * @return 上报结果
     */
    ReportViewResponse reportView(Long userId, String clientIp, Long videoId, Integer progress);

    // ==================== 历史记录管理 ====================

    /**
     * 查询历史记录列表
     * 
     * @param userId   用户ID
     * @param pageNum  页码
     * @param pageSize 每页条数
     * @param isHome 是否首页
     * @return 分页结果
     */
    PageResult<HistoryVideoResponse> getHistoryList(Long userId, Integer pageNum, Integer pageSize, boolean isHome);

    /**
     * 删除单条历史记录
     * 
     * @param userId  用户ID
     * @param videoId 视频ID
     * @return 删除结果
     */
    DeleteHistoryResponse deleteHistory(Long userId, Long videoId);

    /**
     * 清空全部历史记录
     * 
     * @param userId 用户ID
     * @return 清空结果
     */
    ClearHistoryResponse clearAllHistory(Long userId);

    // ==================== 观看进度 ====================

    /**
     * 获取观看进度
     * 
     * @param userId  用户ID
     * @param videoId 视频ID
     * @return 进度信息
     */
    VideoProgressResponse getProgress(Long userId, Long videoId);

    // ==================== 播放量查询 ====================

    /**
     * 获取视频播放量
     * 
     * @param videoId 视频ID
     * @return 播放量信息
     */
    ViewCountResponse getViewCount(Long videoId);

    void batchAddHistory(List<VideoHistory> list);

    void batchDeleteHistory(List<HistoryDelMessage> list);
}

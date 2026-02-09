package ljl.bilibili.movivideointeract.controller.play;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.enums.BusinessCode;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.movivideointeract.model.request.play.QueryHistoryRequest;
import ljl.bilibili.movivideointeract.model.request.play.ReportViewRequest;
import ljl.bilibili.movivideointeract.model.response.play.*;
import ljl.bilibili.movivideointeract.service.play.PlayService;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;

/**
 * 播放相关接口
 * 包含：播放上报、历史记录管理、观看进度、播放量查询
 */
@RestController
@Api(tags = "播放相关接口")
@RequestMapping("/api/v1/play")
@CrossOrigin(value = "*")
@Slf4j
@Validated
public class PlayController {

    @Resource
    private PlayService playService;

    /**
     * 获取当前登录用户ID，若未登录则抛出异常
     */
    private Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(BusinessCode.NOT_LOGIN);
        }
        return userId;
    }

    /**
     * 获取当前登录用户ID，未登录返回null
     */
    private Long getUserIdOrNull() {
        return UserContext.getUserId();
    }

    /**
     * 获取客户端IP（用于未登录用户的防刷）
     */
    private String getClientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        // 多个代理时取第一个IP
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip;
    }

    // ==================== 播放上报 ====================

    /**
     * 上报播放
     * - 登录用户：记录历史 + 计数（防刷）
     * - 未登录用户：仅计数（基于IP防刷）
     */
    @ApiOperation("上报播放")
    @PostMapping("/view/report")
    public Result<ReportViewResponse> reportView(
            @RequestBody @Valid ReportViewRequest request,
            HttpServletRequest httpRequest) {
        Long userId = getUserIdOrNull();
        String clientIp = getClientIp(httpRequest);
        
        ReportViewResponse response = playService.reportView(
                userId,
                clientIp,
                request.getVideoId(),
                request.getProgress());
        return Result.success(response);
    }

    // ==================== 历史记录管理 ====================

    /**
     * 查询历史记录列表
     * 需要登录
     */
    @ApiOperation("查询历史记录列表")
    @GetMapping("/history")
    public Result<PageResult<HistoryVideoResponse>> getHistoryList(@Valid QueryHistoryRequest request) {
        Long userId = requireUserId();
        Integer pageNum = (request != null && request.getPageNum() != null) ? request.getPageNum() : 1;
        Integer pageSize = (request != null && request.getPageSize() != null) ? request.getPageSize() : 20;
        boolean isHome = (request != null && request.getIsHome() != null)?request.getIsHome():false;
        PageResult<HistoryVideoResponse> result = playService.getHistoryList(userId, pageNum, pageSize, isHome);
        return Result.success(result);
    }

    /**
     * 删除单条历史记录
     * 需要登录
     */
    @ApiOperation("删除单条历史记录")
    @PostMapping("/history/delete/{videoId}")
    public Result<DeleteHistoryResponse> deleteHistory(
            @ApiParam(value = "视频ID", required = true) @PathVariable Long videoId) {
        Long userId = requireUserId();
        
        DeleteHistoryResponse response = playService.deleteHistory(userId, videoId);
        return Result.success(response);
    }

    /**
     * 清空全部历史记录
     * 需要登录
     */
    @ApiOperation("清空全部历史记录")
    @PostMapping("/history/clear")
    public Result<ClearHistoryResponse> clearAllHistory() {
        Long userId = requireUserId();
        
        ClearHistoryResponse response = playService.clearAllHistory(userId);
        return Result.success(response);
    }

    // ==================== 观看进度 ====================

    /**
     * 获取观看进度
     * 需要登录，用于续播功能
     */
    @ApiOperation("获取观看进度")
    @GetMapping("/progress/{videoId}")
    public Result<VideoProgressResponse> getProgress(
            @ApiParam(value = "视频ID", required = true) @PathVariable Long videoId) {
        Long userId = requireUserId();
        
        VideoProgressResponse response = playService.getProgress(userId, videoId);
        return Result.success(response);
    }

    // ==================== 播放量查询 ====================

    /**
     * 获取视频播放量
     * 无需登录
     */
    @ApiOperation("获取视频播放量")
    @GetMapping("/view/count/{videoId}")
    public Result<ViewCountResponse> getViewCount(
            @ApiParam(value = "视频ID", required = true) @PathVariable Long videoId) {
        
        ViewCountResponse response = playService.getViewCount(videoId);
        return Result.success(response);
    }
}

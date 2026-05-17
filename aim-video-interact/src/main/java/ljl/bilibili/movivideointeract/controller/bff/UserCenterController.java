package ljl.bilibili.movivideointeract.controller.bff;

import cn.hutool.core.util.StrUtil;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import ljl.bilibili.api.client.usercenter.UserFeignApi;
import ljl.bilibili.api.model.PrivilegeDTO;
import ljl.bilibili.movivideointeract.model.request.collect.*;
import ljl.bilibili.movivideointeract.model.request.play.QueryHistoryRequest;
import ljl.bilibili.movivideointeract.model.response.collect.FolderResponse;
import ljl.bilibili.movivideointeract.model.response.collect.FolderVideoResponse;
import ljl.bilibili.movivideointeract.model.response.collect.RecentCollectVideoResponse;
import ljl.bilibili.movivideointeract.model.response.play.ClearHistoryResponse;
import ljl.bilibili.movivideointeract.model.response.play.DeleteHistoryResponse;
import ljl.bilibili.movivideointeract.model.response.play.HistoryVideoResponse;
import ljl.bilibili.movivideointeract.model.response.like.RecentLikeVideoResponse;
import ljl.bilibili.movivideointeract.service.collect.CollectService;
import ljl.bilibili.movivideointeract.service.like.LikeService;
import ljl.bilibili.movivideointeract.service.play.PlayService;
import ljl.bilibili.movivideointeract.util.SecurityUtils;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.validation.Valid;
import java.util.Collections;
import java.util.List;

/**
 * 个人中心模块（视频模块部分）
 * 历史播放记录管理
 * - 查看历史播放列表（分页）
 * - 清除单条历史记录
 * - 清空历史记录
 * 点赞记录管理
 * - 查询点赞记录列表（分页）
 * 收藏夹管理
 * -  新建收藏夹
 * -  删除收藏夹
 * -  重命名收藏夹
 * -  查询收藏夹列表（分页）
 * -  查询收藏夹中视频列表（分页）
 * -  将单个收藏视频移动到指定收藏夹中
 */
@RestController
@Api(tags = "个人中心(视频管理模块)")
@RequestMapping("/api/v1/usercenter/video")
@CrossOrigin(value = "*")
@Slf4j
@Validated
public class UserCenterController {
    @Resource
    private PlayService playService;
    @Resource
    private CollectService collectService;
    @Resource
    private LikeService likeService;
    @Resource
    private UserFeignApi userFeignApi;

    private PrivilegeDTO getPrivilegeOrDefault(Long userId) {
        try {
            Result<PrivilegeDTO> result = userFeignApi.getPrivilegeByUserId(userId);
            if (result != null && result.getData() != null) {
                return result.getData();
            }
        } catch (Exception e) {
            log.warn("查询用户隐私设置失败，默认放行: userId={}", userId, e);
        }
        return new PrivilegeDTO(1, 1, 1, 1, 1);
    }


    // ==================== 历史记录管理 ===================
    /**
     * 查询历史记录列表
     * 需要登录
     */
    @ApiOperation("查询历史记录列表")
    @GetMapping("/history")
    public Result<PageResult<HistoryVideoResponse>> getHistoryList(@Valid QueryHistoryRequest request) {
        Long userId = SecurityUtils.requireUserId();
        Integer pageNum = (request != null && request.getPageNum() != null) ? request.getPageNum() : 1;
        Integer pageSize = (request != null && request.getPageSize() != null) ? request.getPageSize() : 20;
        boolean isHome = (request != null && request.getIsHome() != null) ? request.getIsHome() : false;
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
        Long userId = SecurityUtils.requireUserId();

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
        Long userId = SecurityUtils.requireUserId();

        ClearHistoryResponse response = playService.clearAllHistory(userId);
        return Result.success(response);
    }

    // ==================== 点赞记录管理 ====================

    @GetMapping("/recent_like")
    @ApiOperation("查看某个用户的点赞列表")
    public Result<List<RecentLikeVideoResponse>> list(@RequestParam String uid,
                                   @RequestParam(defaultValue = "1") int page,
                                   @RequestParam(defaultValue = "10") int pageSize,
                                   @RequestParam(required = false) Long lastTime) {
        Long targetUserId = IdUtil.decode(uid);
        Long currentUserId = SecurityUtils.getUserIdOrNull();
        boolean isSelf = targetUserId.equals(currentUserId);
        if (!isSelf) {
            PrivilegeDTO privilege = getPrivilegeOrDefault(targetUserId);
            if (privilege.getRemotelyLike() != null && privilege.getRemotelyLike() == 0) {
                return Result.success(Collections.emptyList());
            }
        }
        return Result.success(likeService.getRecentLikeVideos(targetUserId, page, pageSize, lastTime));
    }


    // ==================== 收藏记录管理 ====================

    @GetMapping("/recent_collect")
    @ApiOperation("查看某个用户的最近收藏列表")
    public Result<List<RecentCollectVideoResponse>> recentCollect(
            @RequestParam String uid,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int pageSize) {
        Long targetUserId = IdUtil.decode(uid);
        Long currentUserId = SecurityUtils.getUserIdOrNull();
        boolean isSelf = targetUserId.equals(currentUserId);
        if (!isSelf) {
            PrivilegeDTO privilege = getPrivilegeOrDefault(targetUserId);
            if (privilege.getCollectGroup() != null && privilege.getCollectGroup() == 0) {
                return Result.success(Collections.emptyList());
            }
        }
        return Result.success(collectService.getRecentCollectVideos(targetUserId, page, pageSize));
    }

    /**
     * 查询某收藏夹下的收藏视频列表
     */
    @ApiOperation("查询某收藏夹下的收藏视频列表")
    @GetMapping("/folders/{folderId}/videos")
    public Result<PageResult<FolderVideoResponse>> getCollectList(
            @ApiParam(value = "收藏夹ID", required = true) @PathVariable Long folderId,
            @Valid QueryCollectListRequest request) {
        Long userId = SecurityUtils.requireUserId();
        Integer pageNum = (request != null && request.getPageNum() != null) ? request.getPageNum() : 1;
        Integer pageSize = (request != null && request.getPageSize() != null) ? request.getPageSize() : 20;
        PageResult<FolderVideoResponse> result = collectService.getCollectList(userId, folderId, pageNum, pageSize);
        return Result.success(result);
    }

    /**
     * 查询收藏夹列表
     * 场景1：个人中心查看自己 -> 不传 uid、不传 videoId
     * 场景2：查看他人收藏夹 -> 传 uid（受 collectGroup 隐私控制）
     * 场景3：视频页点击收藏弹窗 -> 传 videoId (用于判断是否已收藏)
     */
    @ApiOperation("查询收藏夹列表")
    @GetMapping("/folders")
    public Result<List<FolderResponse>> getFolderList(
            @RequestParam(required = false) String uid,
            @RequestParam(required = false) Long videoId) {
        Long targetUserId;
        boolean isSelf;
        if (StrUtil.isNotBlank(uid)) {
            targetUserId = IdUtil.decode(uid);
            Long currentUserId = SecurityUtils.getUserIdOrNull();
            isSelf = targetUserId.equals(currentUserId);
        } else {
            targetUserId = SecurityUtils.requireUserId();
            isSelf = true;
        }
        if (!isSelf) {
            PrivilegeDTO privilege = getPrivilegeOrDefault(targetUserId);
            if (privilege.getCollectGroup() != null && privilege.getCollectGroup() == 0) {
                return Result.success(Collections.emptyList());
            }
        }
        List<FolderResponse> list = collectService.getFolderList(targetUserId, videoId);
        return Result.success(list);
    }

    /**
     * 新建收藏夹
     */
    @ApiOperation("新建收藏夹")
    @PostMapping("/folders")
    public Result<FolderResponse> createFolder(@RequestBody @Valid CreateFolderRequest request) {
        Long userId = SecurityUtils.requireUserId();
        FolderResponse response = collectService.createFolder(userId, request.getName());
        return Result.success(response);
    }

    /**
     * 重命名收藏夹
     */
    @ApiOperation("重命名收藏夹")
    @PostMapping("/folders/rename")
    public Result<Void> renameFolder(@RequestBody @Valid RenameFolderRequest request) {
        Long userId = SecurityUtils.requireUserId();
        collectService.renameFolder(userId, request.getFolderId(), request.getName());
        return Result.success();
    }

    /**
     * 删除收藏夹
     */
    @ApiOperation("删除收藏夹")
    @PostMapping("/folders/delete")
    public Result<Void> deleteFolder(@RequestBody @Valid DeleteFolderRequest request) {
        Long userId = SecurityUtils.requireUserId();
        collectService.deleteFolder(userId, request.getFolderId());
        return Result.success();
    }

    /**
     * 将收藏移动到指定收藏夹
     */
    @ApiOperation("将收藏移动到指定收藏夹")
    @PostMapping("/videos/{videoId}/move")
    public Result<Void> moveCollect(
            @ApiParam(value = "视频ID", required = true) @PathVariable Long videoId,
            @RequestBody @Valid MoveCollectRequest request) {
        Long userId = SecurityUtils.requireUserId();
        collectService.moveCollect(userId, videoId, request.getSourceFolderId(), request.getTargetFolderId());
        return Result.success();
    }
}

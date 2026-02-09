package ljl.bilibili.movivideointeract.controller.collect;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.enums.BusinessCode;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.movivideointeract.model.request.collect.*;
import ljl.bilibili.movivideointeract.model.response.collect.CollectActionResponse;
import ljl.bilibili.movivideointeract.model.response.collect.FolderResponse;
import ljl.bilibili.movivideointeract.model.response.collect.FolderVideoResponse;
import ljl.bilibili.movivideointeract.service.collect.CollectService;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.validation.Valid;
import java.util.HashSet;
import java.util.List;

/**
 * 收藏和收藏夹的增删改查
 */
@RestController
@Api(tags = "收藏和收藏夹的增删改查")
@RequestMapping("/api/v1/collect")
@CrossOrigin(value = "*")
@Slf4j
@Validated
public class CollectController {

    @Resource
    private CollectService collectService;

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
     * 收藏视频、取消收藏视频
     * 复选框，勾选视屏所在的全部收藏夹
     */
    @ApiOperation("收藏视频")
    @PostMapping("/videos/{videoId}")
    public Result<CollectActionResponse> collectVideo(
            @ApiParam(value = "视频ID", required = true) @PathVariable Long videoId,
            @RequestBody(required = true) @Valid CollectVideoRequest request) {
        Long userId = requireUserId();
        CollectActionResponse response = collectService.syncCollectVideo(
                userId,
                videoId,
                new HashSet<>(request.getFolderIds()));
        return Result.success(response);
    }

    /**
     * 查询某收藏夹下的收藏视频列表
     */
    @ApiOperation("查询某收藏夹下的收藏视频列表")
    @GetMapping("/folders/{folderId}/videos")
    public Result<PageResult<FolderVideoResponse>> getCollectList(
            @ApiParam(value = "收藏夹ID", required = true) @PathVariable Long folderId,
            @Valid QueryCollectListRequest request) {
        Long userId = requireUserId();
        Integer pageNum = (request != null && request.getPageNum() != null) ? request.getPageNum() : 1;
        Integer pageSize = (request != null && request.getPageSize() != null) ? request.getPageSize() : 20;
        PageResult<FolderVideoResponse> result = collectService.getCollectList(userId, folderId, pageNum, pageSize);
        return Result.success(result);
    }

    /**
     * 查询我的收藏夹列表
     * 场景1：个人中心查看 -> 不传 videoId
     * 场景2：视频页点击收藏弹窗 -> 传 videoId (用于判断是否已收藏)
     */
    @ApiOperation("查询我的收藏夹列表")
    @GetMapping("/folders")
    public Result<List<FolderResponse>> getFolderList(
            @RequestParam(required = false) Long videoId) { // 【关键】设置为非必传

        Long userId = requireUserId();
        // Service 层已经适配了 videoId 为 null 的情况
        List<FolderResponse> list = collectService.getFolderList(userId, videoId);
        return Result.success(list);
    }

    /**
     * 新建收藏夹
     */
    @ApiOperation("新建收藏夹")
    @PostMapping("/folders")
    public Result<FolderResponse> createFolder(@RequestBody @Valid CreateFolderRequest request) {
        Long userId = requireUserId();
        FolderResponse response = collectService.createFolder(userId, request.getName());
        return Result.success(response);
    }

    /**
     * 重命名收藏夹
     */
    @ApiOperation("重命名收藏夹")
    @PostMapping("/folders/rename")
    public Result<Void> renameFolder(@RequestBody @Valid RenameFolderRequest request) {
        Long userId = requireUserId();
        collectService.renameFolder(userId, request.getFolderId(), request.getName());
        return Result.success();
    }

    /**
     * 删除收藏夹
     */
    @ApiOperation("删除收藏夹")
    @PostMapping("/folders/delete")
    public Result<Void> deleteFolder(@RequestBody @Valid DeleteFolderRequest request) {
        Long userId = requireUserId();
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
        Long userId = requireUserId();
        collectService.moveCollect(userId, videoId, request.getSourceFolderId(), request.getTargetFolderId());
        return Result.success();
    }
}

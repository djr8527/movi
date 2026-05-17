package ljl.bilibili.movivideointeract.service.collect;

import ljl.bilibili.movivideointeract.model.response.collect.CollectActionResponse;
import ljl.bilibili.movivideointeract.model.response.collect.FolderResponse;
import ljl.bilibili.movivideointeract.model.response.collect.FolderVideoResponse;
import ljl.bilibili.movivideointeract.model.response.collect.RecentCollectVideoResponse;
import ljl.bilibili.util.PageResult;

import java.util.List;
import java.util.Set;

/**
 * 收藏服务接口
 */
public interface CollectService {

    /**
     * 收藏视频/取消收藏视频 全量同步
     * 前端传用户收藏的全部列表过来，然后后端计算差异，找出需要新增的与需要移除的记录
     *
     * @param userId   用户ID
     * @param videoId  视频ID
     * @param folderIds 用户勾选的所有的收藏夹，如果为空，则表示用户取消收藏
     * @return 收藏操作响应
     */
    CollectActionResponse syncCollectVideo(Long userId, Long videoId, Set<Long> folderIds);

    /**
     * 查询某收藏夹下的收藏视频列表
     *
     * @param userId   用户ID
     * @param folderId 收藏夹ID
     * @param pageNum  页码
     * @param pageSize 每页条数
     * @return 分页收藏视频列表
     */
    PageResult<FolderVideoResponse> getCollectList(Long userId, Long folderId, Integer pageNum, Integer pageSize);

    /**
     * 查询用户的收藏夹列表（个人中心 / 视频详情）
     *
     * @param userId 用户ID
     * @param videoId 视频id
     * @return 收藏夹列表
     */
    List<FolderResponse> getFolderList(Long userId,Long videoId);

    /**
     * 新建收藏夹
     *
     * @param userId 用户ID
     * @param name   收藏夹名称
     * @return 新建的收藏夹信息
     */
    FolderResponse createFolder(Long userId, String name);

    /**
     * 重命名收藏夹
     *
     * @param userId   用户ID
     * @param folderId 收藏夹ID
     * @param newName  新名称
     */
    void renameFolder(Long userId, Long folderId, String newName);

    /**
     * 删除收藏夹
     *
     * @param userId   用户ID
     * @param folderId 收藏夹ID
     */
    void deleteFolder(Long userId, Long folderId);

    /**
     * 将收藏移动到指定收藏夹
     *
     * @param userId         用户ID
     * @param videoId        视频ID
     * @param sourceFolderId 源收藏夹ID
     * @param targetFolderId 目标收藏夹ID
     */
    void moveCollect(Long userId, Long videoId, Long sourceFolderId, Long targetFolderId);

    /**
     * 查询最近收藏视频列表（最多100条）
     *
     * @param userId   用户ID
     * @param page     页码
     * @param pageSize 每页条数
     * @return 最近收藏视频列表
     */
    List<RecentCollectVideoResponse> getRecentCollectVideos(Long userId, int page, int pageSize);
}

package ljl.bilibili.movivideointeract.service.collect.impl;

import cn.hutool.core.collection.CollectionUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import ljl.bilibili.enums.BusinessCode;
import ljl.bilibili.enums.SystemCode;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.exception.SystemException;
import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.movivideointeract.client.VideoClient;
import ljl.bilibili.movivideointeract.entity.collect.FavoriteFolder;
import ljl.bilibili.movivideointeract.entity.collect.UserVideoFavorite;
import ljl.bilibili.movivideointeract.entity.collect.VideoFavorite;
import ljl.bilibili.movivideointeract.mapper.collect.FavoriteFolderMapper;
import ljl.bilibili.movivideointeract.mapper.collect.UserVideoFavoriteMapper;
import ljl.bilibili.movivideointeract.mapper.collect.VideoFavoriteMapper;
import ljl.bilibili.movivideointeract.model.dto.VideoInfo;
import ljl.bilibili.movivideointeract.model.enums.*;
import ljl.bilibili.movivideointeract.model.response.collect.CollectActionResponse;
import ljl.bilibili.movivideointeract.model.response.collect.FolderResponse;
import ljl.bilibili.movivideointeract.model.response.collect.FolderVideoResponse;
import ljl.bilibili.movivideointeract.service.collect.CollectService;
import ljl.bilibili.movivideointeract.util.StatLocalBuffer;
import ljl.bilibili.util.PageResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 收藏
 */
@Service
@Slf4j
public class CollectServiceImpl implements CollectService {

    @Resource
    private VideoFavoriteMapper videoFavoriteMapper;
    @Resource
    private UserVideoFavoriteMapper userVideoFavoriteMapper;
    @Resource
    private FavoriteFolderMapper favoriteFolderMapper;
    @Resource
    private TransactionTemplate transactionTemplate;
    @Autowired
    private MinioProperties minioProperties;
    @Resource
    private VideoClient videoClient;
    @Resource
    private StatLocalBuffer statLocalBuffer;
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 收藏视频/取消收藏视频 全量同步
     * 前端传用户收藏的全部列表过来，然后后端计算差异，找出需要新增的与需要移除的记录
     *
     * @param userId    用户ID
     * @param videoId   视频ID
     * @param folderIds 用户勾选的所有的收藏夹，如果为空，则表示用户取消收藏
     * @return 收藏操作响应
     */
    @Override
    public CollectActionResponse syncCollectVideo(Long userId, Long videoId, Set<Long> folderIds) {
        // 1. 基础校验 (判空保护)
        Set<Long> targetFolderIds = (folderIds == null) ? new HashSet<>() : folderIds;

        // 2. RPC 查询视频信息
        VideoInfo videoInfo = videoClient.getVideoInfo(videoId);
        if (videoInfo.getStatus() != VideoFavoriteStatus.VALID.getCode()) {
            throw new BusinessException(BusinessCode.VIDEO_INVALID);
        }

        // 3.执行事务，返回值：Integer changeCount (全局收藏数变化值：+1, -1, 0)
        Integer globalChangeCount = transactionTemplate.execute(status -> {
            try {
                // 1.查出数据库中收藏记录(哪些收藏夹收藏了videoId)
                List<Long> currentFolderIdsList = videoFavoriteMapper.selectFolderIdsByVideoId(userId, videoId);
                Set<Long> currentFolderIds = new HashSet<Long>(currentFolderIdsList);

                // 2.查询差量diff
                // 需要新增的 目标-当前
                Set<Long> toAddIds = new HashSet<>(targetFolderIds);
                toAddIds.removeAll(currentFolderIds);

                // 需要移除的 当前-目标
                Set<Long> toRemoveIds = new HashSet<>(currentFolderIds);
                toRemoveIds.removeAll(targetFolderIds);

                // 3.处理需要移除的收藏记录
                if (!toRemoveIds.isEmpty()) {
                    // 批量删除
                    videoFavoriteMapper.deleteVideoFavoritesBatch(userId, toRemoveIds, videoId);
                    // 批量更新计数
                    favoriteFolderMapper.decreaseFolderVideoCountBatch(userId, toRemoveIds);
                }

                // 4.处理需要新增的收藏记录（新增or重新设置为未删除）
                if (!toAddIds.isEmpty()) {
                    List<VideoFavorite> historyRecords = videoFavoriteMapper.selectBatchIgnoreLogicDelete(userId, videoId, toAddIds);
                    Map<Long, VideoFavorite> historyMap = historyRecords.stream()
                            .collect(Collectors.toMap(VideoFavorite::getFolderId, Function.identity()));
                    List<Long> foldersToIncr = new ArrayList<>();
                    for (Long fid : toAddIds) {
                        VideoFavorite history = historyMap.get(fid);
                        if (history == null) {//新增
                            VideoFavorite newRecord = VideoFavorite.builder()
                                    .userId(userId).videoId(videoId).folderId(fid).build();
                            BeanUtils.copyProperties(videoInfo, newRecord);
                            try {
                                videoFavoriteMapper.insert(newRecord);
                                foldersToIncr.add(fid);
                            } catch (DuplicateKeyException e) {
                                // ignore
                            }
                        } else {//重置
                            videoFavoriteMapper.update(null, new LambdaUpdateWrapper<VideoFavorite>()
                                    .eq(VideoFavorite::getId, history.getId())
                                    .set(VideoFavorite::getIsDeleted, DeletedStatus.NOT_DELETED.getCode())
                                    .set(VideoFavorite::getCreateTime, LocalDateTime.now()) // 刷新时间
                                    .set(VideoFavorite::getVideoTitle, videoInfo.getVideoTitle())
                                    .set(VideoFavorite::getVideoCover, videoInfo.getVideoCover())
                                    .set(VideoFavorite::getAuthorName, videoInfo.getAuthorName())
                                    .set(VideoFavorite::getLength, videoInfo.getLength())); // 刷新冗余
                            foldersToIncr.add(fid);
                        }
                    }

                    // 批量增加文件夹计数
                    if (!foldersToIncr.isEmpty()) {
                        favoriteFolderMapper.increaseFolderVideoCountBatch(userId, new HashSet<>(foldersToIncr));
                    }
                }

                // 5.处理去重关系表
                boolean isNowFavorited = !targetFolderIds.isEmpty();
                boolean wasFavorited = !currentFolderIds.isEmpty();

                if (isNowFavorited) {
                    // 只要有一个收藏夹选中，全局就是已收藏 (Upsert)
                    userVideoFavoriteMapper.insertDuplicateUpdate(userId, videoId, LocalDateTime.now(), LocalDateTime.now());
                } else {
                    // 全部取消了，全局逻辑删除
                    userVideoFavoriteMapper.update(null, new LambdaUpdateWrapper<UserVideoFavorite>()
                            .eq(UserVideoFavorite::getUserId, userId)
                            .eq(UserVideoFavorite::getVideoId, videoId)
                            .set(UserVideoFavorite::getIsDeleted, DeletedStatus.DELETED.getCode()));
                }

                // 计算全局统计变更值 (用于 Buffer)
                // 从无到有: +1
                // 从有到无: -1
                // 从有到有 / 从无到无: 0
                if (!wasFavorited && isNowFavorited) return 1;
                if (wasFavorited && !isNowFavorited) return -1;
                return 0;

            } catch (Exception e) {
                log.error("同步收藏状态失败: u={}, v={}, targets={}", userId, videoId, targetFolderIds, e);
                status.setRollbackOnly();
                throw new SystemException(SystemCode.DB_UPDATE_FAIL);
            }
        });

        // 4. 更新统计服务 (事务后)
        if (globalChangeCount != null && globalChangeCount != 0) {
            statLocalBuffer.increment(BizContentType.BIZ_VIDEO, InteractOperationType.OPERATION_COLLECT, videoId, globalChangeCount);
        }

        // 5. 返回结果
        return CollectActionResponse.builder()
                .videoId(videoId)
                .favorited(!targetFolderIds.isEmpty()) // 只要还有一个选中，就是已收藏
                .favoritedAt(LocalDateTime.now().format(DATE_FORMATTER))
                .build();
    }


    /**
     * 查询某收藏夹下的收藏视频列表
     *
     * @param userId   用户ID
     * @param folderId 收藏夹ID
     * @param pageNum  页码
     * @param pageSize 每页条数
     * @return 分页收藏视频列表
     */
    @Override
    public PageResult<FolderVideoResponse> getCollectList(Long userId, Long folderId, Integer pageNum, Integer pageSize) {
        FavoriteFolder folder = favoriteFolderMapper.selectOne(new LambdaQueryWrapper<FavoriteFolder>()
                .eq(FavoriteFolder::getUserId, userId)
                .eq(FavoriteFolder::getId, folderId)
                .eq(FavoriteFolder::getIsDeleted, DeletedStatus.NOT_DELETED));
        if (folder == null) {
            throw new BusinessException(BusinessCode.FOLDER_ALREADY_DELETED);
        }

        // 查询视频id列表
        Page<VideoFavorite> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<VideoFavorite> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper
                .eq(VideoFavorite::getUserId, userId)
                .eq(VideoFavorite::getFolderId, folderId)
                .eq(VideoFavorite::getIsDeleted, 0L)
                .orderByDesc(VideoFavorite::getCreateTime);
        Page<VideoFavorite> videoFavoritePage = videoFavoriteMapper.selectPage(page, queryWrapper);
        List<VideoFavorite> records = videoFavoritePage.getRecords();

        if (records.isEmpty()) {
            return PageResult.of(new ArrayList<>(), 0L);
        }

        List<FolderVideoResponse> responseList = new ArrayList<>();
        for (VideoFavorite videoFavorite : records) {
            FolderVideoResponse folderVideoResponse = FolderVideoResponse.builder()
                    .videoId(videoFavorite.getVideoId())
                    .title(videoFavorite.getVideoTitle())
                    .coverUrl(minioProperties.getEndpoint() + videoFavorite.getVideoCover())
                    .duration(videoFavorite.getLength())
                    .folderId(videoFavorite.getFolderId())
                    .folderName(folder.getName())
                    .folderVideoCount(folder.getVideoCount())
                    .favoritedAt(videoFavorite.getCreateTime().format(DATE_FORMATTER))
                    .build();
            responseList.add(folderVideoResponse);
        }

        long total = videoFavoritePage.getTotal();
        return PageResult.of(responseList, total);
    }

    /**
     * 查询用户的收藏夹列表
     * 两种场景：
     * 1）个人中心查询收藏夹列表 userId
     * 2）单个视频下查询收藏夹列表 userId+videoId
     *
     * @param userId 用户ID
     * @return 收藏夹列表
     */
    @Override
    public List<FolderResponse> getFolderList(Long userId, Long videoId) {
        LambdaQueryWrapper<FavoriteFolder> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper
                .eq(FavoriteFolder::getUserId, userId)
                .eq(FavoriteFolder::getIsDeleted, DeletedStatus.NOT_DELETED.getCode())
                .orderByDesc(FavoriteFolder::getCreateTime);
        List<FavoriteFolder> folders = favoriteFolderMapper.selectList(queryWrapper);
        List<FolderResponse> responses = new ArrayList<>();

        if (folders.isEmpty()) {
            return responses;
        }

        Set<Long> collectFolders = new HashSet<>();
        if (videoId != null) {
            collectFolders = new HashSet<>(videoFavoriteMapper.selectFolderIdsByVideoId(userId, videoId));
        }

        for (FavoriteFolder folder : folders) {
            FolderResponse response = new FolderResponse();
            BeanUtils.copyProperties(folder, response);
            response.setIsCollect(collectFolders.contains(folder.getId()));
            responses.add(response);
        }

        return responses;
    }

    /**
     * 新建收藏夹
     *
     * @param userId 用户ID
     * @param name   收藏夹名称
     * @return 新建的收藏夹信息
     */
    @Override
    public FolderResponse createFolder(Long userId, String name) {
        FavoriteFolder favoriteFolder = FavoriteFolder
                .builder()
                .userId(userId)
                .name(name)
                .build();
        try{
            int row = favoriteFolderMapper.insert(favoriteFolder);//生成id并自动回填}
            if (row > 0) {
                log.info("用户:{}新建收藏夹成功，收藏夹ID：{}，收藏夹名称：{}", userId, favoriteFolder.getId(), name);
                return FolderResponse.builder()
                        .id(favoriteFolder.getId())
                        .name(name)
                        .isDefault(false)
                        .visibility(FavoriteFolderVisibility.PUBLIC.getCode())
                        .videoCount(0)
                        .build();
            }
        }catch(Exception e){
            throw new SystemException(SystemCode.DB_INSERT_FAIL);
        }

        return null;
    }

    /**
     * 重命名收藏夹
     *
     * @param userId   用户ID
     * @param folderId 收藏夹ID
     * @param newName  新名称
     */
    @Override
    public void renameFolder(Long userId, Long folderId, String newName) {
        int rows = favoriteFolderMapper.updateFolderName(newName, userId, folderId);
        if (rows > 0) {
            log.info("用户:{}重命名收藏夹成功，收藏夹ID：{}，新名称：{}", userId, folderId, newName);
        }
    }

    /**
     * 删除收藏夹（级联删除所有视频记录）
     *
     * @param userId   用户ID
     * @param folderId 收藏夹ID
     */
    @Override
    public void deleteFolder(Long userId, Long folderId) {

        FavoriteFolder folder = favoriteFolderMapper.selectById(folderId);
        if (folder == null || !folder.getUserId().equals(userId)) {
            throw new BusinessException(BusinessCode.FOLDER_NOT_FOUND);
        }

        //是否是默认收藏夹
        if (FavoriteFolderType.DEFAULT.getCode() == folder.getIsDefault()) {
            throw new BusinessException(BusinessCode.DEFAULT_NOT_ALLOW_DELETE);
        }

        transactionTemplate.executeWithoutResult(status -> {
            try {
                // 1.查询要删除的收藏夹中的视频ids
                List<Long> videoIds = videoFavoriteMapper.selectVideoIdsByFolderId(userId, folderId);

                // 2.级联删除
                LambdaUpdateWrapper<VideoFavorite> wrapper = new LambdaUpdateWrapper<>();
                wrapper.eq(VideoFavorite::getUserId, userId)
                        .eq(VideoFavorite::getFolderId, folderId)
                        .eq(VideoFavorite::getIsDeleted, DeletedStatus.NOT_DELETED.getCode())
                        .set(VideoFavorite::getIsDeleted, DeletedStatus.DELETED.getCode());
                videoFavoriteMapper.update(null, wrapper);

                //3.删除收藏夹
                int rows = favoriteFolderMapper.deleteById(folderId);
                if (rows > 0) {
                    log.info("用户:{}删除收藏夹成功，收藏夹ID：{}", userId, folderId);
                }

                if (CollectionUtil.isNotEmpty(videoIds)) {
                    //4.1 查询还在其他收藏夹中的视频id
                    Set<Long> survivors = new HashSet<>(videoFavoriteMapper.selectExistingVideoIds(userId, videoIds));

                    //4.2 找出全局消失的videoIds
                    Set<Long> globallyRemovedIdsSet = new HashSet<>(videoIds);
                    globallyRemovedIdsSet.removeAll(survivors);

                    if (CollectionUtil.isNotEmpty(globallyRemovedIdsSet)) {
                        // 4.3 更新全局去重表
                        List<Long> globallyRemovedIds = new ArrayList<>(globallyRemovedIdsSet);
                        userVideoFavoriteMapper.updateBatchDeleted(userId, globallyRemovedIds);

                        // 4.4 更新视频统计计数(事务管理器)
                        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                for (Long vid : globallyRemovedIds) {
                                    statLocalBuffer.increment(BizContentType.BIZ_VIDEO, InteractOperationType.OPERATION_COLLECT, vid, -1);
                                }
                            }
                        });

                    }
                    log.info("用户:{} 删除收藏夹成功，FolderID:{}，关联视频数:{}", userId, folderId, videoIds.size());
                }
            } catch (Exception e) {
                log.error("删除收藏夹事务失败: u={}, f={}", userId, folderId, e);
                status.setRollbackOnly();
                throw new SystemException(SystemCode.DB_UPDATE_FAIL);
            }
        });
    }

    /**
     * 将收藏移动到指定收藏夹
     *
     * @param userId         用户ID
     * @param videoId        视频ID
     * @param targetFolderId 目标收藏夹ID
     */
    @Override
    public void moveCollect(Long userId, Long videoId, Long sourceFolderId, Long targetFolderId) {
        FavoriteFolder folderSource = favoriteFolderMapper.selectById(sourceFolderId);
        FavoriteFolder folderTarget = favoriteFolderMapper.selectById(targetFolderId);

        if (folderSource == null || folderTarget == null) {
            throw new BusinessException(BusinessCode.FOLDER_NOT_FOUND);
        }

        //校验收藏夹非空
        if (folderSource.getIsDeleted() > 0 || folderTarget.getIsDeleted() > 0) {
            throw new BusinessException(BusinessCode.FOLDER_ALREADY_DELETED);
        }

        transactionTemplate.executeWithoutResult(status -> {
            try {
                // 源文件夹记录删除，计数-1
                int deleteRows = videoFavoriteMapper.update(null, new LambdaUpdateWrapper<VideoFavorite>()
                        .eq(VideoFavorite::getVideoId, videoId)
                        .eq(VideoFavorite::getUserId, userId)
                        .eq(VideoFavorite::getFolderId, sourceFolderId)
                        .eq(VideoFavorite::getIsDeleted, DeletedStatus.NOT_DELETED.getCode())
                        .eq(VideoFavorite::getStatus, VideoFavoriteStatus.VALID.getCode())
                        .set(VideoFavorite::getIsDeleted, System.currentTimeMillis()));

                if (deleteRows == 0) {
                    throw new BusinessException(BusinessCode.FAVORITE_RECORD_NOT_EXIST);
                }

                favoriteFolderMapper.update(null, new LambdaUpdateWrapper<FavoriteFolder>()
                        .eq(FavoriteFolder::getId, sourceFolderId)
                        .setSql("video_count = video_count-1"));

                // 目标文件夹插入，计数+1
                boolean needCount = false;
                try {
                    videoFavoriteMapper.insert(VideoFavorite.builder()
                            .userId(userId)
                            .folderId(targetFolderId)
                            .videoId(videoId)
                            .build());
                    needCount = true;
                } catch (DuplicateKeyException e) {
                    log.info("用户:{}将收藏视频移动到目标收藏夹失败,目标视频已经存在，视频ID：{}，目标收藏夹ID：{}", userId, videoId, targetFolderId);
                }

                if (needCount) {
                    favoriteFolderMapper.update(null, new LambdaUpdateWrapper<FavoriteFolder>()
                            .eq(FavoriteFolder::getId, targetFolderId)
                            .setSql("video_count = video_count+1"));
                }
            } catch (BusinessException e) {
                status.setRollbackOnly();
                throw e; // 保持业务异常的原始错误码
            } catch (Exception e) {
                status.setRollbackOnly();
                log.error("移动收藏夹异常", e);
                throw new SystemException(SystemCode.DB_UPDATE_FAIL, "移动收藏视频DB更新失败");
            }
        });
    }
}

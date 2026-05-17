package ljl.bilibili.movivideointeract.facade;

import ljl.bilibili.movivideointeract.manager.BasicInfoManager;
import ljl.bilibili.movivideointeract.model.dto.StatsInfo;
import ljl.bilibili.movivideointeract.model.dto.UserInfoDetail;
import ljl.bilibili.movivideointeract.model.dto.VideoInfoDetail;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import ljl.bilibili.movivideointeract.manager.StatsCacheManager;
import ljl.bilibili.movivideointeract.manager.StatusCacheManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.List;
import java.util.Map;


@Component
@Slf4j
public class CacheFacade {
    @Resource
    private StatsCacheManager statsCacheManager;
    @Resource
    private StatusCacheManager statusCacheManager;
    @Resource
    private BasicInfoManager basicInfoManager;

    // =================================================
    // 1. 统计计数接口 (Count)
    // =================================================

    /**
     * 获取单个业务对象的统计数据
     * @param bizType 业务类型-视频/评论
     * @param bizId 业务id
     * @return 统计数据map
     */
    public StatsInfo getStatsSingleton(BizContentType bizType, Long bizId) {
        // 复用批量接口，或者保留原来的单条查询逻辑
        return statsCacheManager.queryStats(bizType, bizId);
    }

    /**
     * 批量获取统计数据
     * @param bizType 业务类型-视频/评论
     * @param bizIds 业务id
     * @return 统计数据map
     */
    public Map<Long, StatsInfo> getStatsBatch(BizContentType bizType, List<Long> bizIds) {
        return statsCacheManager.queryStatsBatch(bizType, bizIds);
    }

    // =================================================
    // 2. 用户状态接口 (Status) 是否收藏、点赞、关注
    // =================================================

    /**
     * 获取单个交互行为的状态
     * @param userId 用户id
     * @param bizType 业务类型
     * @param opType 交互行为
     * @param bizId 业务id
     * @return 成功操作/取消操作
     */
    public boolean getInteractStatusSingleton(Long userId, BizContentType bizType, InteractOperationType opType, Long bizId){
        return statusCacheManager.getInteractStatus(userId, bizType, opType, bizId);
    }

    /**
     * 获取多个交互行为的状态
     * @param userId 用户id
     * @param bizType 业务类型
     * @param opType 交互行为
     * @param bizIds 业务id集合
     * @return 成功操作/取消操作集合
     */
    public Map<Long,Boolean> getInteractStatusBatch(Long userId, BizContentType bizType, InteractOperationType opType, List<Long> bizIds){
        return statusCacheManager.getInteractStatusBatch(userId, bizType, opType, bizIds);
    }

    /**
     * 查询单个用户关注状态
     * @param userId 当前用户id
     * @param id 被查询用户id
     * @return 是否关注
     */
    public boolean getRelationStatusSingleton(Long userId, Long id){
        return getRelationStatusBatch(userId, Collections.singletonList(id)).get(id);
    }

    /**
     * 查询多个用户关注状态
     * @param userId 当前用户id
     * @param ids 用户id集合
     * @return 是否关注集合
     */
    public Map<Long,Boolean> getRelationStatusBatch(Long userId, List<Long> ids){
        return statusCacheManager.getRelationStatus(userId, ids);
    }

    // =================================================
    // 3. 基础信息接口 (UserInfo / VideoInfo)
    // =================================================

    /**
     * 根据用户ID获取用户基础信息（昵称、头像、简介）
     * 先查 Redis 缓存，未命中则查镜像库并回填缓存
     *
     * @param id 用户ID
     * @return 用户信息，不存在或 id 为 null 时返回 null
     */
    public UserInfoDetail getUserInfo(Long id) {
        return basicInfoManager.getUserInfo(id);
    }

    /**
     * 根据视频ID获取视频基础信息（标题、封面、播放地址等）
     * 先查 Redis 缓存，未命中则查镜像库并回填缓存
     *
     * @param id 视频ID
     * @return 视频信息，不存在或 id 为 null 时返回 null
     */
    public VideoInfoDetail getVideoInfo(Long id) {
        return basicInfoManager.getVideoInfo(id);
    }

    /**
     * 批量获取用户基础信息（昵称、头像、简介）
     * 先查 Redis 缓存，未命中的 ID 从镜像库查询并异步回填缓存，存在穿透保护
     *
     * @param userIds 用户ID列表
     * @return userId -> UserInfoDetail 映射，不存在或 null/空列表时返回空 Map
     */
    public Map<Long, UserInfoDetail> getUserInfoBatch(List<Long> userIds) {
        return basicInfoManager.getUserInfoBatch(userIds);
    }

    /**
     * 批量获取视频基础信息（标题、封面、播放地址等）
     * 先查 Redis 缓存，未命中的 ID 从镜像库查询并异步回填缓存，存在穿透保护
     *
     * @param videoIds 视频ID列表
     * @return videoId -> VideoInfoDetail 映射，不存在或 null/空列表时返回空 Map
     */
    public Map<Long, VideoInfoDetail> getVideoInfoBatch(List<Long> videoIds) {
        return basicInfoManager.getVideoInfoBatch(videoIds);
    }
}

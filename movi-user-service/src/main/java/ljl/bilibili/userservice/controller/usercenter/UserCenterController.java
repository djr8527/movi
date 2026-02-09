package ljl.bilibili.userservice.controller.usercenter;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.exception.SystemException;
import ljl.bilibili.userservice.entity.UserInfo;
import ljl.bilibili.userservice.entity.UserStat;
import ljl.bilibili.userservice.model.response.follow.FollowStatResponse;
import ljl.bilibili.userservice.model.response.self_center.UserProfileResponse;
import ljl.bilibili.userservice.service.user_center.follow.FollowService;
import ljl.bilibili.userservice.service.user_center.self_center.SelfCenterService;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static ljl.bilibili.enums.ResultCode.PARAM_ERROR;
import static ljl.bilibili.enums.ResultCode.SYSTEM_ERROR;
import static ljl.bilibili.userservice.enums.UserErrorCode.LOGIN_EXPIRED;

@RestController
@RequestMapping("/usercenter")
@Api(tags = "用户中心聚合接口")
@Slf4j
public class UserCenterController {

    @Resource
    private FollowService followService;   // 查关注/粉丝
    @Resource
    private SelfCenterService selfCenterService; // 查获赞/播放 (新服务)
    @Resource(name = "userProfileAggThreadPoolExecutor")
    private ThreadPoolTaskExecutor executor;

    // @Resource
    // private VideoService videoService;     // 查投稿
    // @Resource
    // private CollectionService collectionService; // 查收藏

    /**
     * 1. 获取用户主页头部信息 (聚合查询)
     * 场景：打开个人主页，顶部的那一大块信息
     */
    @GetMapping("/profile/{uid}")
    @ApiOperation("获取个人主页头部信息")
    public Result<UserProfileResponse> getUserProfile(@PathVariable String uid) {
        if (StrUtil.isBlank(uid)) {
            throw new BusinessException(PARAM_ERROR);
        }
        Long targetUserId = IdUtil.decode(uid);
        Long currentUserId = UserContext.getUserId(); // 可能为 null (未登录)
        boolean isSelf = targetUserId.equals(currentUserId);

        UserProfileResponse response = new UserProfileResponse();
        response.getUserInfo().setUid(uid);
        response.getRelation().setIsSelf(isSelf);

        // 使用 CompletableFuture 并行查询 3 大块数据，提升接口响应速度
        // 任务 A: 查基础信息 (MySQL user_info)
        CompletableFuture<Void> infoFuture = CompletableFuture.runAsync(() -> {
            UserInfo userInfo = selfCenterService.getUserInfoById(targetUserId);
            if (userInfo != null) {
                BeanUtil.copyProperties(userInfo, response.getUserInfo());
            }
        },executor);

        // 任务 B: 查关注/粉丝数 (Redis/FollowService)
        CompletableFuture<Void> followFuture = CompletableFuture.runAsync(() -> {
            FollowStatResponse stats = followService.getFollowStat(targetUserId);
            response.getStats().setFollowingCount(stats.getIdolCount());
            response.getStats().setFansCount(stats.getFansCount());
        },executor);

        // 任务 C: 查获赞/播放数 (Redis/MySQL user_stat)
        CompletableFuture<Void> statFuture = CompletableFuture.runAsync(() -> {
            UserStat stat = selfCenterService.getUserStatById(targetUserId);
            response.getStats().setLikeCount(stat == null ? 0L : stat.getTotalLikeCount());
            response.getStats().setPlayCount(stat == null ? 0L : stat.getTotalPlayCount());
        },executor);

        // 任务 D: 查关注状态 (仅当看别人且已登录时)
        CompletableFuture<Void> relationFuture = CompletableFuture.runAsync(() -> {
            if (!isSelf && currentUserId != null) {
                // 复用之前的 checkIsFollowBatch 或新建单个查询方法
                // 这里假设你加了一个单条查询的方法 checkIsFollow
                Map<Long, Boolean> followMap = followService.checkIsFollowBatch(currentUserId, Collections.singletonList(targetUserId));
                response.getRelation().setIsFollowed(followMap.get(targetUserId));
            } else {
                response.getRelation().setIsFollowed(false);
            }
        },executor);

        // 等待所有任务完成 (通常 50ms 内搞定)
        try {
            CompletableFuture.allOf(infoFuture, followFuture, statFuture, relationFuture).join();
        } catch (Exception e) {
            log.error("用户主页数据聚合异常", e);
            throw new SystemException(SYSTEM_ERROR, "数据加载失败");
        }
        return Result.success(response);
    }

    /**
     * 2. 获取投稿列表 (栏目：投稿)
     */
    @GetMapping("/works")
    @ApiOperation("获取用户投稿列表")
    public Result<PageResult<VideoResponse>> getUserWorks(
            @RequestParam String uid,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "latest") String sort) { // sort: latest, hot

        Long targetUserId = IdUtil.decode(uid);
        Long currentUserId = UserContext.getUserId();

        // 权限控制：看自己能看所有，看别人只能看已发布
        boolean onlyPublished = !targetUserId.equals(currentUserId);

        return Result.success(videoService.listUserVideos(targetUserId, page, size, onlyPublished, sort));
    }

    // todo 获取视频合集列表



    /**
     * 3. 获取收藏夹列表 (栏目：收藏)
     */
    @GetMapping("/collections")
    @ApiOperation("获取用户收藏夹")
    public Result<List<CollectionGroupResponse>> getCollections(@RequestParam String uid) {
        Long targetUserId = IdUtil.decode(uid);
        Long currentUserId = UserContext.getUserId();

        // 权限控制：看自己返回全部，看别人只返回公开的(open_type=1)
        boolean onlyPublic = !targetUserId.equals(currentUserId);

        return Result.success(collectionService.listUserGroups(targetUserId, onlyPublic));
    }

    /**
     * 4. 更新个人资料 (设置 - 仅自己)
     */
    @PostMapping("/update")
    @ApiOperation("更新个人资料")
    public Result<Void> updateProfile(@RequestBody UserUpdateReq req) {
        Long currentUserId = UserContext.getUserId();
        if (currentUserId == null) {
            throw new BusinessException(LOGIN_EXPIRED);
        }

        // 只能改自己的
        userService.updateUserInfo(currentUserId, req);
        return Result.success();
    }


    /**
     * 4. 更新权限设置(设置 - 仅自己)
     */
    @PostMapping("/update")
    @ApiOperation("更新个人资料")
    public Result<Void> updateProfile(@RequestBody UserUpdateReq req) {
        Long currentUserId = UserContext.getUserId();
        if (currentUserId == null) {
            throw new BusinessException(LOGIN_EXPIRED);
        }
        // 只能改自己的
        userService.updateUserInfo(currentUserId, req);
        return Result.success();
    }
}

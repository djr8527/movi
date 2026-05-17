package ljl.bilibili.userservice.controller.bff;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.api.model.UserRelationDTO;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.exception.SystemException;
import ljl.bilibili.userservice.entity.UserInfo;
import ljl.bilibili.userservice.entity.UserStat;
import ljl.bilibili.userservice.model.request.self_center.EditUserCenterPrivilegeRequest;
import ljl.bilibili.userservice.model.request.self_center.UpdateUserInfoRequest;
import ljl.bilibili.userservice.model.request.self_center.UploadImageRequest;
import ljl.bilibili.userservice.model.response.follow.FollowStatResponse;
import ljl.bilibili.userservice.model.response.follow.IdolOrFansListResponse;
import ljl.bilibili.userservice.model.response.self_center.PrivilegeResponse;
import ljl.bilibili.userservice.model.response.self_center.UploadImageResponse;
import ljl.bilibili.userservice.model.response.self_center.UserProfileResponse;
import ljl.bilibili.userservice.service.user_center.follow.FollowService;
import ljl.bilibili.userservice.service.user_center.self_center.SelfCenterService;
import ljl.bilibili.userservice.util.ObjectStorageUrlUtil;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import java.util.concurrent.CompletableFuture;

import static ljl.bilibili.enums.ResultCode.PARAM_ERROR;
import static ljl.bilibili.enums.ResultCode.SYSTEM_ERROR;
import static ljl.bilibili.userservice.enums.UserErrorCode.LOGIN_EXPIRED;

/**
 * 个人中心服务
 * - 查询关注列表/粉丝列表
 */
@RestController
@Api(tags = "个人中心(用户管理模块)")
@RequestMapping("/api/v1/usercenter/profile")
@CrossOrigin(value = "*")
@Slf4j
public class UserCenterController {

    @Resource
    private FollowService followService;
    @Resource
    private SelfCenterService selfCenterService; // 查获赞/播放 (新服务)
    @Resource(name = "userProfileAggThreadPoolExecutor")
    private ThreadPoolTaskExecutor executor;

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
                response.getUserInfo().setAvatar(ObjectStorageUrlUtil.generateAvatarUrl(userInfo.getAvatar()));
                response.getUserInfo().setBackground(ObjectStorageUrlUtil.generateBackgroundUrl(userInfo.getBackground()));
            }
        }, executor);

        // 任务 B: 查关注/粉丝数 (Redis/FollowService)
        CompletableFuture<Void> followFuture = CompletableFuture.runAsync(() -> {
            FollowStatResponse stats = followService.getFollowStat(targetUserId);
            response.getStats().setFollowingCount(stats.getIdolCount());
            response.getStats().setFansCount(stats.getFansCount());
        }, executor);

        // 任务 C: 查获赞/播放数 (Redis/MySQL user_stat)
        CompletableFuture<Void> statFuture = CompletableFuture.runAsync(() -> {
            UserStat stat = selfCenterService.getUserStatById(targetUserId);
            response.getStats().setLikeCount(stat == null ? 0L : stat.getTotalLikeCount());
            response.getStats().setPlayCount(stat == null ? 0L : stat.getTotalPlayCount());
        }, executor);

        // 任务 D: 查关注状态 (仅当看别人且已登录时)
        CompletableFuture<Void> relationFuture = CompletableFuture.runAsync(() -> {
            if (!isSelf && currentUserId != null) {
                // 复用之前的 checkIsFollowBatch 或新建单个查询方法
                // 这里假设你加了一个单条查询的方法 checkIsFollow
                UserRelationDTO relationDTO = followService.checkIsFollowBatch(currentUserId, targetUserId);
                response.getRelation().setIsFollowed(relationDTO.getIsFollow());
            } else {
                response.getRelation().setIsFollowed(false);
            }
        }, executor);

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
     * 1. 获取关注列表 (我的关注 / 别人的关注)
     * 场景：点击用户主页的“关注”
     */
    @GetMapping("/following/list")
    public Result<PageResult<IdolOrFansListResponse>> getFollowingList(
            @RequestParam String uid,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        Long targetUserId = IdUtil.decode(uid);
        Long currentUserId = UserContext.getUserId();
        if (!targetUserId.equals(currentUserId)) {
            PrivilegeResponse privilege = selfCenterService.getPrivilege(targetUserId);
            if (privilege.getIdolList() != null && privilege.getIdolList() == 0) {
                return Result.success(PageResult.empty());
            }
        }
        return Result.success(followService.getIdolList(targetUserId, page, size));
    }

    /**
     * 2. 获取粉丝列表 (我的粉丝 / 别人的粉丝)
     * 场景：点击用户主页的“粉丝”
     */
    @GetMapping("/fans/list")
    public Result<PageResult<IdolOrFansListResponse>> getFansList(
            @RequestParam String uid,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        Long targetUserId = IdUtil.decode(uid);
        Long currentUserId = UserContext.getUserId();
        if (!targetUserId.equals(currentUserId)) {
            PrivilegeResponse privilege = selfCenterService.getPrivilege(targetUserId);
            if (privilege.getFansList() != null && privilege.getFansList() == 0) {
                return Result.success(PageResult.empty());
            }
        }
        return Result.success(followService.getFansList(targetUserId, page, size));
    }

    /**
     * 3. 聚合查询：关注数 + 粉丝数
     * 场景：用户个人主页头部展示
     * 不要搞两个接口分别查，一次 HTTP 请求拿完
     */
    @GetMapping("/follow/count/{uid}")
    public Result<FollowStatResponse> getFollowStat(@PathVariable String uid) {
        // 返回对象包含：followingCount, fansCount
        Long userId = IdUtil.decode(uid);
        FollowStatResponse response = followService.getFollowStat(userId);
        response.setUid(uid);
        return Result.success(response);
    }

    /**
     * 获取头像上传预签名URL
     */
    @PostMapping("/uploadAvatar")
    @ApiOperation("上传用户头像")
    public Result<UploadImageResponse> uploadAvatar(@Validated @RequestBody UploadImageRequest request) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(LOGIN_EXPIRED);
        }
        return Result.success(selfCenterService.uploadAvatar(request));
    }

    /**
     * 获取背景图上传预签名URL
     */
    @PostMapping("/uploadBackground")
    @ApiOperation("上传用户背景图")
    public Result<UploadImageResponse> uploadBackground(@Validated @RequestBody UploadImageRequest request) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(LOGIN_EXPIRED);
        }
        return Result.success(selfCenterService.uploadBackground(request));
    }

    /**
     * 4. 更新个人资料 (设置 - 仅自己)，仅更新请求中传入的字段，用户 ID 从 UserContext 取。
     */
    @PostMapping("/profile")
    @ApiOperation("更新个人资料")
    public Result<Void> updateUserInfo(@RequestBody UpdateUserInfoRequest request) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(LOGIN_EXPIRED);
        }
        selfCenterService.updateUserInfo(userId, request);
        return Result.success();
    }

    /**
     * 5. 获取当前用户隐私设置
     */
    @GetMapping("/privilege")
    @ApiOperation("获取隐私设置")
    public Result<PrivilegeResponse> getPrivilege() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(LOGIN_EXPIRED);
        }
        return Result.success(selfCenterService.getPrivilege(userId));
    }

    /**
     * 6. 更新权限设置 (设置 - 仅自己)，0/1 控制各维度是否可见，用户 ID 从 UserContext 取。
     */
    @PostMapping("/privilege")
    @ApiOperation("更新权限设置")
    public Result<Void> updatePrivilege(@RequestBody EditUserCenterPrivilegeRequest request) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(LOGIN_EXPIRED);
        }
        selfCenterService.updatePrivilege(userId, request);
        return Result.success();
    }
}


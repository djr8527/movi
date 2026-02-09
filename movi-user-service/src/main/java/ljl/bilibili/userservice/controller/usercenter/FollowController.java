package ljl.bilibili.userservice.controller.usercenter;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.userservice.model.response.follow.FollowStatResponse;
import ljl.bilibili.userservice.model.response.follow.IdolOrFansListResponse;
import ljl.bilibili.userservice.service.user_center.follow.FollowService;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static ljl.bilibili.enums.ResultCode.PARAM_ERROR;
import static ljl.bilibili.userservice.enums.UserErrorCode.FOLLOW_ID_NULL;
import static ljl.bilibili.userservice.enums.UserErrorCode.NOT_ALLOW_FOLLOW;

@RestController
@Api(tags = "关注功能")
@RequestMapping("/usercenter/follow")
@Slf4j
public class FollowController {
    @Resource
    private FollowService followService;

    @PostMapping("/follow/{followeeId}")
    @ApiOperation("关注用户")
    public Result<Void> follow(@PathVariable String followeeId) {
        if (StrUtil.isBlank(followeeId)) {
            throw new BusinessException(FOLLOW_ID_NULL);
        }
        Long followingId = IdUtil.decode(followeeId);
        Long followerId = UserContext.getUserId();
        if (followerId.equals(followingId)) {
            throw new BusinessException(NOT_ALLOW_FOLLOW, "禁止关注自己");
        }
        followService.follow(followerId, followingId);
        return Result.success();
    }

    @PostMapping("/unfollow/{followeeId}")
    @ApiOperation("取关用户")
    public Result<Void> unFollow(@PathVariable String followeeId) {
        if (StrUtil.isBlank(followeeId)) {
            throw new BusinessException(FOLLOW_ID_NULL);
        }
        Long followingId = IdUtil.decode(followeeId);
        Long followerId = UserContext.getUserId();
        if (followerId.equals(followingId)) {
            throw new BusinessException(NOT_ALLOW_FOLLOW, "禁止取关自己");
        }
        followService.unFollow(followerId, followingId);
        return Result.success();
    }

    /**
     * 3. 获取关注列表 (我的关注 / 别人的关注)
     * 场景：点击用户主页的“关注”
     */
    @GetMapping("/following/list")
    public Result<PageResult<IdolOrFansListResponse>> getFollowingList(
            @RequestParam String uid,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        Long userId = IdUtil.decode(uid);
        return Result.success(followService.getIdolList(userId, page, size));
    }

    /**
     * 4. 获取粉丝列表 (我的粉丝 / 别人的粉丝)
     * 场景：点击用户主页的“粉丝”
     */
    @GetMapping("/fans/list")
    public Result<PageResult<IdolOrFansListResponse>> getFansList(
            @RequestParam String uid,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        Long userId = IdUtil.decode(uid);
        return Result.success(followService.getFansList(userId, page, size));
    }

    /**
     * 5. 聚合查询：关注数 + 粉丝数
     * 场景：用户个人主页头部展示
     * 不要搞两个接口分别查，一次 HTTP 请求拿完
     */
    @GetMapping("/count/{uid}")
    public Result<FollowStatResponse> getFollowStat(@PathVariable String uid) {
        // 返回对象包含：followingCount, fansCount
        Long userId = IdUtil.decode(uid);
        FollowStatResponse response = followService.getFollowStat(userId);
        response.setUid(uid);
        return Result.success(response);
    }

    /**
     * 6. 批量查询关注状态
     * 场景：刷视频 Feed 流时，后端需判断列表里的 10 个作者，我分别关注了谁
     * 入参：作者ID列表 [1001, 1002, 1003...]
     * 出参：Map<String, Boolean> {1001: true, 1002: false...}
     */
    @PostMapping("/isFollow/batch")
    public Result<Map<String, Boolean>> checkIsFollowBatch(@RequestBody List<String> targetUids) {
        if (CollUtil.isEmpty(targetUids)) {
            return Result.success(Collections.emptyMap());
        }
        if (targetUids.size() > 100) {
            throw new BusinessException(PARAM_ERROR, "单次查询数量不能超过 100");
        }
        List<Long> targetIds = targetUids.stream().map(IdUtil::decode).collect(Collectors.toList());
        Long currentUserId = UserContext.getUserId();
        Map<Long, Boolean> serviceResult = followService.checkIsFollowBatch(currentUserId, targetIds);
        Map<String, Boolean> responseMap = new HashMap<>(serviceResult.size());
        serviceResult.forEach((k, v) -> {
            responseMap.put(IdUtil.encode(k), v);
        });
        return Result.success(responseMap);
    }
}

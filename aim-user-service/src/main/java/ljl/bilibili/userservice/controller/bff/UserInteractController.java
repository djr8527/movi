package ljl.bilibili.userservice.controller.bff;

import cn.hutool.core.util.StrUtil;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.userservice.service.user_center.follow.FollowService;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

import static ljl.bilibili.userservice.enums.UserErrorCode.FOLLOW_ID_NULL;
import static ljl.bilibili.userservice.enums.UserErrorCode.NOT_ALLOW_FOLLOW;


@RestController
@RequestMapping("/api/v1/usercenter/interact")
@Slf4j
@CrossOrigin("*")
@Api(tags = "互动服务(用户)")
public class UserInteractController {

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
}

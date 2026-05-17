package ljl.bilibili.userservice.controller.inner;

import ljl.bilibili.api.client.usercenter.UserFeignApi;
import ljl.bilibili.api.model.PrivilegeDTO;
import ljl.bilibili.api.model.UserRelationDTO;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.userservice.model.response.self_center.PrivilegeResponse;
import ljl.bilibili.userservice.service.user_center.follow.FollowService;
import ljl.bilibili.userservice.service.user_center.self_center.SelfCenterService;
import ljl.bilibili.util.Result;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.List;

@RestController
@RequestMapping("/api/v1/usercenter")
public class InnerUserCenterController implements UserFeignApi {
    @Resource
    private FollowService followService;
    @Resource
    private SelfCenterService selfCenterService;

    /**
     * 查询用户是否关注
     *
     * @param userIds 用户id列表
     * @return 是否关注
     */
    @Override
    public Result<List<UserRelationDTO>> getUserRelationById(Long userId, List<Long> userIds) {
        return Result.success(followService.checkIsFollowBatch(userId, userIds));
    }

    @Override
    public Result<PrivilegeDTO> getPrivilegeByUserId(Long userId) {
        PrivilegeResponse privilege = selfCenterService.getPrivilege(userId);
        PrivilegeDTO dto = new PrivilegeDTO();
        BeanUtils.copyProperties(privilege, dto);
        return Result.success(dto);
    }
}

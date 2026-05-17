package ljl.bilibili.api.client.usercenter;

import ljl.bilibili.api.model.PrivilegeDTO;
import ljl.bilibili.api.model.UserRelationDTO;
import ljl.bilibili.util.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

/**
 * 远程调用接口
 * - 查询用户关注信息
 * - 查询用户隐私设置
 */
@FeignClient(name = "user-service", path = "/api/v1/usercenter")
public interface UserFeignApi {
    /**
     * 查询用户是否关注
     *
     * @param userIds 用户id列表
     * @return 是否关注
     */
    @PostMapping("/inner/check/isFollow/{userId}")
    Result<List<UserRelationDTO>> getUserRelationById(@PathVariable("userId") Long userId, @RequestBody List<Long> userIds);

    /**
     * 查询用户隐私设置
     *
     * @param userId 用户id
     * @return 隐私设置
     */
    @GetMapping("/inner/privilege/{userId}")
    Result<PrivilegeDTO> getPrivilegeByUserId(@PathVariable("userId") Long userId);
}

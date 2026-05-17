package ljl.bilibili.userservice.controller.admin;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.userservice.model.request.admin.BanUserRequest;
import ljl.bilibili.userservice.model.response.admin.AdminUserVO;
import ljl.bilibili.userservice.service.admin.AdminUserService;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.validation.Valid;

@RestController
@RequestMapping("/api/v1/admin/user")
@Slf4j
@Api(tags = "后台管理-用户管理")
public class AdminUserController {

    @Resource
    private AdminUserService adminUserService;

    @ApiOperation("用户列表")
    @GetMapping("/list")
    public Result<PageResult<AdminUserVO>> listUsers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer size) {
        return Result.data(adminUserService.listUsers(keyword, status, page, size));
    }

    @ApiOperation("封禁用户")
    @PostMapping("/ban")
    public Result<Void> banUser(@Valid @RequestBody BanUserRequest request) {
        adminUserService.banUser(request);
        return Result.success();
    }

    @ApiOperation("解封用户")
    @PostMapping("/unban")
    public Result<Void> unbanUser(@RequestParam String uid) {
        Long userId = IdUtil.decode(uid);
        adminUserService.unbanUser(userId);
        return Result.success();
    }
}

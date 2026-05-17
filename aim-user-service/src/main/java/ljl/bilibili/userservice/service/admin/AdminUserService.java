package ljl.bilibili.userservice.service.admin;

import ljl.bilibili.userservice.model.request.admin.BanUserRequest;
import ljl.bilibili.userservice.model.response.admin.AdminUserVO;
import ljl.bilibili.util.PageResult;

public interface AdminUserService {
    PageResult<AdminUserVO> listUsers(String keyword, String status, Integer page, Integer size);
    void banUser(BanUserRequest request);
    void unbanUser(Long userId);
}

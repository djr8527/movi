package ljl.bilibili.userservice.service.user_center.self_center;

import ljl.bilibili.userservice.entity.UserInfo;
import ljl.bilibili.userservice.entity.UserStat;
import ljl.bilibili.userservice.model.request.self_center.EditUserCenterPrivilegeRequest;
import ljl.bilibili.userservice.model.request.self_center.UpdateUserInfoRequest;
import ljl.bilibili.userservice.model.request.self_center.UploadImageRequest;
import ljl.bilibili.userservice.model.response.self_center.PrivilegeResponse;
import ljl.bilibili.userservice.model.response.self_center.UploadImageResponse;

public interface SelfCenterService {
    UserStat getUserStatById(Long userId);
    UserInfo getUserInfoById(Long userId);

    /**
     * 获取用户隐私设置
     */
    PrivilegeResponse getPrivilege(Long userId);

    /**
     * 更新个人资料，仅更新请求中非 null 的字段。
     */
    Boolean updateUserInfo(Long userId, UpdateUserInfoRequest request);

    /**
     * 更新权限设置（0/1 控制各维度可见性）。
     */
    Boolean updatePrivilege(Long userId, EditUserCenterPrivilegeRequest request);

    /**
     * 获取头像上传预签名URL
     */
    UploadImageResponse uploadAvatar(UploadImageRequest request);

    /**
     * 获取背景图上传预签名URL
     */
    UploadImageResponse uploadBackground(UploadImageRequest request);
}

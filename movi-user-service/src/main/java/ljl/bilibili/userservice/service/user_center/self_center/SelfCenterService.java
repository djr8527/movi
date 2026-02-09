package ljl.bilibili.userservice.service.user_center.self_center;

import ljl.bilibili.userservice.entity.UserInfo;
import ljl.bilibili.userservice.entity.UserStat;

public interface SelfCenterService {
    UserStat getUserStatById(Long userId);
    UserInfo getUserInfoById(Long userId);
}

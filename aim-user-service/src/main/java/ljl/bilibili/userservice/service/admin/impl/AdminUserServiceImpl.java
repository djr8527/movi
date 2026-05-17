package ljl.bilibili.userservice.service.admin.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import ljl.bilibili.enums.roles.AuthRole;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.userservice.entity.User;
import ljl.bilibili.userservice.entity.UserInfo;
import ljl.bilibili.userservice.entity.UserStat;
import ljl.bilibili.userservice.enums.UserErrorCode;
import ljl.bilibili.userservice.mapper.UserInfoMapper;
import ljl.bilibili.userservice.mapper.UserMapper;
import ljl.bilibili.userservice.mapper.UserStatMapper;
import ljl.bilibili.userservice.model.request.admin.BanUserRequest;
import ljl.bilibili.userservice.model.response.admin.AdminUserVO;
import ljl.bilibili.userservice.service.admin.AdminUserService;
import ljl.bilibili.userservice.util.ObjectStorageUrlUtil;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.util.PageResult;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class AdminUserServiceImpl implements AdminUserService {

    @Resource
    private UserMapper userMapper;
    @Resource
    private UserInfoMapper userInfoMapper;
    @Resource
    private UserStatMapper userStatMapper;

    @Override
    public PageResult<AdminUserVO> listUsers(String keyword, String status, Integer page, Integer size) {
        // 分页查询 User 表
        Page<User> pageParam = new Page<>(page, size);
        LambdaQueryWrapper<User> queryWrapper = new LambdaQueryWrapper<>();
        if (StrUtil.isNotBlank(keyword)) {
            queryWrapper.like(User::getUid, keyword);
        }
        if (StrUtil.isNotBlank(status)) {
            AuthRole role = AuthRole.getByCode(status);
            if (role == null) {
                throw new BusinessException(UserErrorCode.USER_ROLE_INVALID);
            }
            queryWrapper.eq(User::getRole, role);
        }
        queryWrapper.orderByDesc(User::getCreateTime);
        Page<User> userPage = userMapper.selectPage(pageParam, queryWrapper);

        List<User> userList = userPage.getRecords();
        if (userList.isEmpty()) {
            return PageResult.empty();
        }

        // 批量查询 UserInfo 和 UserStat
        List<Long> userIds = userList.stream().map(User::getId).collect(Collectors.toList());

        Map<Long, UserInfo> userInfoMap = userInfoMapper.selectBatchIds(userIds)
                .stream().collect(Collectors.toMap(UserInfo::getUserId, v -> v, (a, b) -> a));

        Map<Long, UserStat> userStatMap = userStatMapper.selectBatchIds(userIds)
                .stream().collect(Collectors.toMap(UserStat::getUserId, v -> v, (a, b) -> a));

        // 组装 VO
        List<AdminUserVO> voList = new ArrayList<>();
        for (User user : userList) {
            AdminUserVO vo = new AdminUserVO();
            vo.setUid(user.getUid());
            vo.setRole(user.getRole() != null ? user.getRole().getCode() : null);
            vo.setPhoneNumber(maskPhone(user.getPhoneNumber()));
            vo.setMailNumber(user.getMailNumber());
            vo.setBanReason(user.getBanReason());
            vo.setBanExpireTime(user.getBanExpireTime());
            vo.setCreateTime(user.getCreateTime());

            UserInfo info = userInfoMap.get(user.getId());
            if (info != null) {
                vo.setNickName(info.getNickName());
                vo.setAvatar(ObjectStorageUrlUtil.generateAvatarUrl(info.getAvatar()));
            }

            UserStat stat = userStatMap.get(user.getId());
            if (stat != null) {
                vo.setVideoCount(stat.getVideoCount());
                vo.setTotalPlayCount(stat.getTotalPlayCount());
            }

            voList.add(vo);
        }

        return PageResult.of(voList, userPage.getTotal());
    }

    @Override
    public void banUser(BanUserRequest request) {
        Long userId = IdUtil.decode(request.getUid());
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(UserErrorCode.USER_NOT_FOUND);
        }
        LambdaUpdateWrapper<User> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(User::getId, userId)
                .set(User::getRole, AuthRole.BANNED)
                .set(User::getBanReason, request.getBanReason())
                .set(User::getBanExpireTime, request.getBanExpireTime());
        userMapper.update(null, updateWrapper);
    }

    @Override
    public void unbanUser(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(UserErrorCode.USER_NOT_FOUND);
        }
        LambdaUpdateWrapper<User> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(User::getId, userId)
                .set(User::getRole, AuthRole.USER)
                .set(User::getBanReason, null)
                .set(User::getBanExpireTime, null);
        userMapper.update(null, updateWrapper);
    }

    /**
     * 手机号脱敏：中间4位用****替换
     */
    private String maskPhone(String phone) {
        if (StrUtil.isBlank(phone) || phone.length() < 7) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }
}

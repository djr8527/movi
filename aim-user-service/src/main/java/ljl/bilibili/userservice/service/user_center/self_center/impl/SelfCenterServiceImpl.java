package ljl.bilibili.userservice.service.user_center.self_center.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.io.FileUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import ljl.bilibili.enums.BusinessCode;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.minio.template.MinioTemplate;
import ljl.bilibili.minio.util.MinioUtil;
import ljl.bilibili.userservice.entity.Privilege;
import ljl.bilibili.userservice.entity.UserInfo;
import ljl.bilibili.userservice.entity.UserStat;
import ljl.bilibili.userservice.enums.UserErrorCode;
import ljl.bilibili.userservice.mapper.PrivilegeMapper;
import ljl.bilibili.userservice.mapper.UserInfoMapper;
import ljl.bilibili.userservice.mapper.UserStatMapper;
import ljl.bilibili.userservice.model.request.self_center.EditUserCenterPrivilegeRequest;
import ljl.bilibili.userservice.model.request.self_center.UpdateUserInfoRequest;
import ljl.bilibili.userservice.model.request.self_center.UploadImageRequest;
import ljl.bilibili.userservice.model.response.self_center.PrivilegeResponse;
import ljl.bilibili.userservice.model.response.self_center.UploadImageResponse;
import ljl.bilibili.userservice.service.user_center.self_center.SelfCenterService;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.UUID;

/**
 * 个人主页
 */
@Service
public class SelfCenterServiceImpl implements SelfCenterService {
    @Resource
    private UserInfoMapper userInfoMapper;
    @Resource
    private UserStatMapper userStatMapper;
    @Resource
    private PrivilegeMapper privilegeMapper;
    @Resource
    private MinioTemplate minioTemplate;
    @Resource
    private MinioProperties minioProperties;

    @Override
    public UserStat getUserStatById(Long userId) {
        return userStatMapper.selectById(userId);
    }

    @Override
    public UserInfo getUserInfoById(Long userId) {
        return userInfoMapper.selectById(userId);
    }

    @Override
    public Boolean updateUserInfo(Long userId, UpdateUserInfoRequest request) {
        if (userId == null) {
            throw new BusinessException(BusinessCode.NOT_LOGIN);
        }
        if (request == null) {
            return true;
        }
        UserInfo existing = userInfoMapper.selectById(userId);
        if (existing == null) {
            throw new BusinessException(UserErrorCode.USER_INFO_NOT_FOUND);
        }
        BeanUtil.copyProperties(request, existing);
        return userInfoMapper.updateById(existing) > 0;
    }

    @Override
    public UploadImageResponse uploadAvatar(UploadImageRequest request) {
        return generatePresignedUpload(minioProperties.getBucket().getAvatar(), request.getFileName());
    }

    @Override
    public UploadImageResponse uploadBackground(UploadImageRequest request) {
        return generatePresignedUpload(minioProperties.getBucket().getBackground(), request.getFileName());
    }

    private UploadImageResponse generatePresignedUpload(String bucket, String fileName) {
        String suffix = FileUtil.getSuffix(fileName);
        String objectKey = cn.hutool.core.date.DateUtil.thisYear() + "/"
                + (cn.hutool.core.date.DateUtil.thisMonth() + 1) + "/"
                + cn.hutool.core.date.DateUtil.thisDayOfMonth() + "/"
                + UUID.randomUUID() + "." + suffix;
        String presignedUrl = MinioUtil.execute(() ->
                minioTemplate.getPresignedUrl(bucket, objectKey));
        return new UploadImageResponse(presignedUrl, objectKey);
    }

    @Override
    public PrivilegeResponse getPrivilege(Long userId) {
        Privilege existing = privilegeMapper.selectOne(
                new LambdaQueryWrapper<Privilege>().eq(Privilege::getUserId, userId));
        PrivilegeResponse response = new PrivilegeResponse();
        if (existing != null) {
            response.setCollectGroup(existing.getCollectGroup())
                    .setRemotelyLike(existing.getRemotelyLike())
                    .setFansList(existing.getFansList())
                    .setIdolList(existing.getIdolList())
                    .setVideoSubmission(existing.getVideoSubmission());
        } else {
            response.setCollectGroup(1).setRemotelyLike(1).setFansList(1).setIdolList(1).setVideoSubmission(1);
        }
        return response;
    }

    @Override
    public Boolean updatePrivilege(Long userId, EditUserCenterPrivilegeRequest request) {
        if (userId == null) {
            throw new BusinessException(BusinessCode.NOT_LOGIN);
        }
        if (request == null) {
            return true;
        }
        Privilege existing = privilegeMapper.selectOne(
                new LambdaQueryWrapper<Privilege>().eq(Privilege::getUserId, userId));
        if (existing == null) {
            Privilege newPrivilege = request.toEntity(userId);
            return privilegeMapper.insert(newPrivilege) > 0;
        }
        BeanUtil.copyProperties(request, existing);
        return privilegeMapper.updateById(existing) > 0;
    }
}

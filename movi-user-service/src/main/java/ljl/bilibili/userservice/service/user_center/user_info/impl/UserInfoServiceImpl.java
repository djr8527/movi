package ljl.bilibili.userservice.service.user_center.user_info.impl;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.github.yulichang.wrapper.MPJLambdaWrapper;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.errors.*;
import ljl.bilibili.client.notice.SendNoticeClient;
import ljl.bilibili.userservice.entity.User;
import ljl.bilibili.userservice.entity.Follow;
import ljl.bilibili.userservice.entity.UserInfo;
import ljl.bilibili.userservice.mapper.FollowMapper;
import ljl.bilibili.userservice.mapper.UserCenterServiceMapper;
import ljl.bilibili.userservice.mapper.UserInfoMapper;
import ljl.bilibili.userservice.mapper.UserMapper;
import ljl.bilibili.userservice.model.response.self_center.UserInfoResponse;
import ljl.bilibili.userservice.service.user_center.user_info.UserInfoService;
import ljl.bilibili.util.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.annotation.Resource;
import java.io.IOException;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static ljl.bilibili.userservice.constant.AuthConstant.*;


@Service
public class UserInfoServiceImpl implements UserInfoService {

    @Resource
    UserMapper userMapper;
    @Resource
    FollowMapper followMapper;
    @Resource
    MinioClient minioClient;
    @Value("${minio.bucket.name}")
    private String bucketName;
    String filePath="https://labilibili.com/";
    @Resource
    SendNoticeClient sendNoticeClient;
    @Resource
    UserCenterServiceMapper userCenterServiceMapper;
    @Autowired
    private UserInfoMapper userInfoMapper;

    @Override
    public Result<UserInfoResponse> getUserInfo(Integer selfId, Integer visitedId){
        MPJLambdaWrapper<User> fansCountWrapper=new MPJLambdaWrapper<>();
        MPJLambdaWrapper<User> idolCountWrapper=new MPJLambdaWrapper<>();
        fansCountWrapper.eq(User::getId,visitedId);
        fansCountWrapper.leftJoin(Follow.class,Follow::getIdolId, User::getId);
        idolCountWrapper.eq(User::getId,visitedId);
        idolCountWrapper.leftJoin(Follow.class,Follow::getFansId, User::getId);
        UserInfoResponse userInfoResponse = userCenterServiceMapper.getUserInfo(visitedId)
                .setFansCount(Math.toIntExact(userMapper.selectCount(fansCountWrapper)))
                .setIdolCount(Math.toIntExact(userMapper.selectCount(idolCountWrapper)));
        if(selfId>0){
            LambdaQueryWrapper<Follow> followLambdaQueryWrapper=new LambdaQueryWrapper<>();
            followLambdaQueryWrapper.eq(Follow::getFansId,selfId);
            followLambdaQueryWrapper.eq(Follow::getIdolId,visitedId);
            if(followMapper.selectList(followLambdaQueryWrapper).size()>0){
                userInfoResponse.setIsFollowing(true);
            }else {
                userInfoResponse.setIsFollowing(false);
            }
        }
        return Result.data(userInfoResponse);
    }
    /**
     *修改用户信息并发送数据同步消息
     */
    @Override
    public Result<Boolean> editSelfInfo(MultipartFile file, Integer userId, String nickname, String intro) throws ServerException, InsufficientDataException, ErrorResponseException, IOException, NoSuchAlgorithmException, InvalidKeyException, InvalidResponseException, XmlParserException, InternalException {
        Map<String,Object> map=new HashMap<>();
        LambdaUpdateWrapper<UserInfo> wrapper=new LambdaUpdateWrapper<>();
        wrapper.eq(UserInfo::getUserId,userId);
        map.put(TABLE_ID,userId);
        map.put(OPERATION_TYPE,OPERATION_TYPE_UPDATE);
        map.put(TABLE_NAME,USER_TABLE_NAME);
        if(file!=null){
            String coverName=UUID.randomUUID().toString().substring(0,10)+file.getOriginalFilename();
            minioClient.putObject(PutObjectArgs.builder().contentType(file.getContentType()).stream(file.getInputStream(),-1,10485760).bucket(bucketName).object(coverName).build());
            String url= filePath+bucketName+"/"+coverName;
            map.put(USER_COVER,url);
            wrapper.set(UserInfo::getAvatar,url);
        }
        if(nickname!=null){
            map.put(USER_NICKNAME,nickname);
            wrapper.set(UserInfo::getNickName,nickname);
        }
        if(intro!=null){
            map.put(USER_INTRO,intro);
            wrapper.set(UserInfo::getIntro,intro);
        }
        userInfoMapper.update(null,wrapper);
        sendNoticeClient.sendDBChangeNotice(map);
        return Result.success(true);
    }
}

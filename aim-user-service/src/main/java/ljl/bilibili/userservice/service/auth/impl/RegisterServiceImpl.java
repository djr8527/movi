package ljl.bilibili.userservice.service.auth.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import ljl.bilibili.userservice.entity.Privilege;
import ljl.bilibili.userservice.entity.User;
import ljl.bilibili.userservice.entity.UserInfo;
import ljl.bilibili.userservice.entity.UserStat;
import ljl.bilibili.userservice.enums.UserErrorCode;
import ljl.bilibili.userservice.mapper.PrivilegeMapper;
import ljl.bilibili.userservice.mapper.UserInfoMapper;
import ljl.bilibili.userservice.mapper.UserMapper;
import ljl.bilibili.userservice.mapper.UserStatMapper;
import ljl.bilibili.userservice.model.bo.UserAuthBO;
import ljl.bilibili.userservice.model.request.auth.RegisterRequest;
import ljl.bilibili.userservice.service.auth.RegisterService;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.userservice.util.NicknameUtils;
import ljl.bilibili.userservice.util.ObjectStorageUrlUtil;
import ljl.bilibili.enums.roles.AuthRole;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.util.JwtUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;

import static ljl.bilibili.userservice.constant.AuthConstant.*;


@Slf4j
@Service
public class RegisterServiceImpl implements RegisterService {
    @Resource
    private UserMapper userMapper;
    @Resource
    private PrivilegeMapper privilegeMapper;
    @Resource
    private UserStatMapper userStatMapper;
    // @Resource
    // private SendNoticeClient client;

    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private UserInfoMapper userInfoMapper;

    /**
     * 手机号/邮箱注册
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public UserAuthBO register(RegisterRequest request){
        // 1.1 判断密码和确认密码是否相等
        if(!request.getPassword().equals(request.getConfirmPassword())){
            throw new BusinessException(UserErrorCode.PASSWORD_NOT_MATCH);
        }

        // 1.2 校验验证码
        if (StrUtil.isBlank(request.getCaptcha())) {
            throw new BusinessException(UserErrorCode.VERIFIED_CODE_NULL, "验证码不能为空");
        }

        // 确定去 Redis 取哪个 Key
        String redisKey;
        if (StrUtil.isNotBlank(request.getPhoneNumber())) {
            redisKey = LOGIN_PHONE_VERIFIED_CODE_KEY_PREFIX + request.getPhoneNumber();
        } else if (StrUtil.isNotBlank(request.getMailNumber())) {
            redisKey = LOGIN_MAIL_VERIFIED_CODE_KEY_PREFIX + request.getMailNumber();
        } else {
            throw new BusinessException(UserErrorCode.PARAM_NULL);
        }

        String serverCode = stringRedisTemplate.opsForValue().get(redisKey);

        // 验证码过期 (Redis里没了) 或 不匹配
        if (serverCode == null || !serverCode.equals(request.getCaptcha())) {
            throw new BusinessException(UserErrorCode.VERIFIED_CODE_NOT_MATCH);
        }

        // 验证通过后，立即删除验证码，防止二次使用
        stringRedisTemplate.delete(redisKey);

        // 2. 查询是否已经注册
        LambdaQueryWrapper<User> wrapper=new LambdaQueryWrapper<>();
        // 动态拼接：只有当字段不为空时，才加入 OR 条件
        wrapper
                .eq(StrUtil.isNotBlank(request.getPhoneNumber()),User::getPhoneNumber,request.getPhoneNumber())
                .eq(StrUtil.isNotBlank(request.getMailNumber()),User::getMailNumber,request.getMailNumber());

        // 如果查到了记录，说明已存在
        if (userMapper.selectCount(wrapper) > 0) {
            throw new BusinessException(UserErrorCode.USER_ALREADY_EXISTED);
        }

        // 3.组装实体入库
        User user = request.toEntity();
        // 手动调用mbp的雪花算法生成器获取雪花算法
        long id = IdWorker.getId();
        user.setId(id);
        // 基于id混淆生成uid
        String uid = IdUtil.encode(id);
        user.setUid(uid);
        // BCrypt存储加密密码
        user.setPassword(BCrypt.hashpw(user.getPassword(),BCrypt.gensalt()));

        // 插入用户账户表
        userMapper.insert(user);
        UserInfo userInfo = new UserInfo();
        userInfo.setUserId(id);

        // 随机生成用户昵称
        String nickName = NicknameUtils.generate();
        userInfo.setNickName(nickName);
        // 随机设置用户头像
        String avatar = ObjectStorageUrlUtil.generateRandomAvatar();
        userInfo.setAvatar(avatar);
        // 随机生成用户空间背景
        String background = ObjectStorageUrlUtil.generateRandomBackground();
        userInfo.setBackground(background);

        // 插入用户基本信息表
        userInfoMapper.insert(userInfo);

        // 插入用户数据表
        userStatMapper.insert(UserStat.init(id));
        // 插入隐私设置表
        privilegeMapper.insert(new Privilege().setUserId(user.getId()));

        // TODO 发送数据库变更通知
        //            CompletableFuture<Void> sendDBChangeNotice = CompletableFuture.runAsync(() -> {
        //         ObjectMapper objectMapper = new ObjectMapper();
        //         Map<String, Object> map = objectMapper.convertValue(user, Map.class);
        //         map.put(AuthConstant.TABLE_NAME, AuthConstant.USER_TABLE_NAME);
        //         map.put(AuthConstant.OPERATION_TYPE, AuthConstant.OPERATION_TYPE_ADD);
        //         map.remove(AuthConstant.TABLE_IGNORE_USERNAME);
        //         map.remove(AuthConstant.TABLE_IGNORE_PASSWORD);
        //         map.remove(AuthConstant.TABLE_IGNORE_PHONE_NUMBER);
        //         map.remove(AuthConstant.TABLE_IGNORE_MAIL_NUMBER);
        //         client.sendDBChangeNotice(map);
        // //            });

        //4.返回结果，生成token
        return  UserAuthBO.builder()
                .uid(uid)
                .nickName(nickName)
                .avatar(ObjectStorageUrlUtil.generateAvatarUrl(avatar))
                .accessToken(JwtUtil.generateShortToken(id, AuthRole.USER)) //强制注册为普通用户，不能拿前端传来的角色数据
                .refreshToken(JwtUtil.generateLongToken(id,AuthRole.USER))
                .build();
    }
}

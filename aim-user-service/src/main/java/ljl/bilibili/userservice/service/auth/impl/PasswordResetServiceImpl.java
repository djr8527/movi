package ljl.bilibili.userservice.service.auth.impl;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import ljl.bilibili.userservice.entity.User;
import ljl.bilibili.userservice.enums.UserErrorCode;
import ljl.bilibili.userservice.mapper.UserMapper;
import ljl.bilibili.userservice.model.request.auth.PasswordResetRequest;
import ljl.bilibili.userservice.service.auth.PasswordResetService;
import ljl.bilibili.exception.BusinessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;

import static ljl.bilibili.userservice.constant.AuthConstant.LOGIN_MAIL_VERIFIED_CODE_KEY_PREFIX;
import static ljl.bilibili.userservice.constant.AuthConstant.LOGIN_PHONE_VERIFIED_CODE_KEY_PREFIX;

@Service
public class PasswordResetServiceImpl implements PasswordResetService {
    @Resource
    private UserMapper userMapper;
    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public void passwordReset(PasswordResetRequest request) {
        // 1.校验参数
        String mailNumber = request.getMailNumber();
        String phoneNumber = request.getPhoneNumber();
        if(StrUtil.isAllBlank(mailNumber,phoneNumber)){
            throw new BusinessException(UserErrorCode.PARAM_NULL);
        }

        String captcha = request.getCaptcha();
        if(StrUtil.isBlank(captcha)){
            throw new BusinessException(UserErrorCode.VERIFIED_CODE_NULL);
        }

        String password = request.getPassword();
        String confirmPassword = request.getConfirmPassword();
        if(StrUtil.isBlank(password) || StrUtil.isBlank(confirmPassword) || !password.equals(confirmPassword)){
            throw new BusinessException(UserErrorCode.PASSWORD_NOT_MATCH);
        }

        // 2.校验验证码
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

        // 3.查询用户
        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(StrUtil.isNotBlank(phoneNumber),User::getPhoneNumber,phoneNumber)
                .eq(StrUtil.isNotBlank(mailNumber),User::getMailNumber,mailNumber);
        User user = userMapper.selectOne(wrapper);
        if(user == null){
            throw new BusinessException(UserErrorCode.USER_NOT_FOUND);
        }

        // 4.更新用户密码信息
        password = BCrypt.hashpw(password,BCrypt.gensalt());
        user.setPassword(password);
        userMapper.updateById(user);
    }
}

package ljl.bilibili.userservice.service.auth.impl;

import cn.hutool.captcha.LineCaptcha;
import cn.hutool.core.lang.Validator;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.aliyun.dysmsapi20170525.Client;
import com.aliyun.dysmsapi20170525.models.SendSmsRequest;
import com.aliyun.dysmsapi20170525.models.SendSmsResponse;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import io.jsonwebtoken.Claims;
import ljl.bilibili.constant.AuthConstant;
import ljl.bilibili.enums.roles.AuthRole;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.userservice.entity.User;
import ljl.bilibili.userservice.entity.UserInfo;
import ljl.bilibili.userservice.enums.UserErrorCode;
import ljl.bilibili.userservice.mapper.UserInfoMapper;
import ljl.bilibili.userservice.mapper.UserMapper;
import ljl.bilibili.userservice.model.bo.UserAuthBO;
import ljl.bilibili.userservice.model.request.auth.MailNumberLoginRequest;
import ljl.bilibili.userservice.model.request.auth.PasswordLoginRequest;
import ljl.bilibili.userservice.model.request.auth.PhoneNumberLoginRequest;
import ljl.bilibili.userservice.model.response.auth.CaptchaResponse;
import ljl.bilibili.userservice.service.auth.LoginService;
import ljl.bilibili.userservice.util.ObjectStorageUrlUtil;
import ljl.bilibili.util.JwtUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.concurrent.TimeUnit;

import static ljl.bilibili.userservice.constant.AuthConstant.*;


/**
 *登录
 */
@Service
@Slf4j
public class LoginServiceImpl implements LoginService {
    @Resource
    private UserMapper userMapper;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private UserInfoMapper userInfoMapper;

    @Resource
    private Client smsClient;

    @Resource
    private JavaMailSender mailSender;

    @Value("${spring.mail.nickname}")
    private String nickname;

    @Value("${spring.mail.username}")
    private String sender;


    /**
     * 密码登录
     **/
    @Override
    public UserAuthBO loginByPassword(PasswordLoginRequest request) {
        // 1.参数校验
        String account = request.getAccount();
        if(StrUtil.isBlank(account)){
            throw new BusinessException(UserErrorCode.PARAM_NULL);
        }

        String captcha = request.getCaptcha();
        if(StrUtil.isBlank(captcha)){
            throw new BusinessException(UserErrorCode.VERIFIED_CODE_NULL);
        }

        String password = request.getPassword();
        if(StrUtil.isBlank(password)){
            throw new BusinessException(UserErrorCode.PASSWORD_NOT_MATCH);
        }

        // 2. 校验验证码
        checkCaptcha(CAPTCHA_KEY_PREFIX+request.getVerifyKey(),captcha);

        // 3.查用户
        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<>();
        if (account.contains("@")) {
            // 1. 如果包含 @，肯定是邮箱
            wrapper.eq(User::getMailNumber, account);
        } else if (Validator.isMobile(account)) {
            // 2.手机号验证
            wrapper.eq(User::getPhoneNumber,account);
        } else {
            // 3. 其他情况，默认当做 UID 处理
            wrapper.eq(User::getUid, account);
        }

        User user = userMapper.selectOne(wrapper);
        if(user==null){
            throw new BusinessException(UserErrorCode.USER_NOT_FOUND);
        }
        
        // 校验密码
        if(!BCrypt.checkpw(password, user.getPassword())){
            throw new BusinessException(UserErrorCode.PASSWORD_NOT_MATCH);
        }

        return processLoginSuccess(user, false);
    }

    @Override
    public UserAuthBO adminLoginByPassword(PasswordLoginRequest request) {
        // 1.参数校验
        String account = request.getAccount();
        if(StrUtil.isBlank(account)){
            throw new BusinessException(UserErrorCode.PARAM_NULL);
        }

        String captcha = request.getCaptcha();
        if(StrUtil.isBlank(captcha)){
            throw new BusinessException(UserErrorCode.VERIFIED_CODE_NULL);
        }

        String password = request.getPassword();
        if(StrUtil.isBlank(password)){
            throw new BusinessException(UserErrorCode.PASSWORD_NOT_MATCH);
        }

        // 2. 校验验证码
        checkCaptcha(CAPTCHA_KEY_PREFIX+request.getVerifyKey(),captcha);

        // 3.查用户
        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<>();
        if (account.contains("@")) {
            wrapper.eq(User::getMailNumber, account);
        } else if (Validator.isMobile(account)) {
            wrapper.eq(User::getPhoneNumber,account);
        } else {
            wrapper.eq(User::getUid, account);
        }

        User user = userMapper.selectOne(wrapper);
        if(user==null){
            throw new BusinessException(UserErrorCode.USER_NOT_FOUND);
        }

        // 校验密码
        if(!BCrypt.checkpw(password, user.getPassword())){
            throw new BusinessException(UserErrorCode.PASSWORD_NOT_MATCH);
        }

        return processLoginSuccess(user, true);
    }

    @Override
    public UserAuthBO loginByEmail(MailNumberLoginRequest mailNumberLoginRequest) {
        // 1.校验参数
        String mailNumber = mailNumberLoginRequest.getMailNumber();
        String captcha = mailNumberLoginRequest.getCaptcha();

        if(StrUtil.isBlank(mailNumber)){
            throw new BusinessException(UserErrorCode.PARAM_NULL);
        }

        if(StrUtil.isBlank(captcha)){
            throw new BusinessException(UserErrorCode.VERIFIED_CODE_NULL);
        }
        // 2.校验验证码
        checkCaptcha(LOGIN_MAIL_VERIFIED_CODE_KEY_PREFIX +mailNumber,captcha);

        // 3.查用户
        LambdaQueryWrapper<User> userAuthQueryWrapper = new LambdaQueryWrapper<>();
        userAuthQueryWrapper.eq(User::getMailNumber,mailNumber);
        User user = userMapper.selectOne(userAuthQueryWrapper);
        if(user==null){
            throw new BusinessException(UserErrorCode.USER_INFO_NOT_FOUND);
        }

        // 4.执行统一登录逻辑
        return processLoginSuccess(user, false);
    }

    @Override
    public UserAuthBO adminLoginByEmail(MailNumberLoginRequest mailNumberLoginRequest) {
        String mailNumber = mailNumberLoginRequest.getMailNumber();
        String captcha = mailNumberLoginRequest.getCaptcha();

        if(StrUtil.isBlank(mailNumber)){
            throw new BusinessException(UserErrorCode.PARAM_NULL);
        }

        if(StrUtil.isBlank(captcha)){
            throw new BusinessException(UserErrorCode.VERIFIED_CODE_NULL);
        }

        checkCaptcha(LOGIN_MAIL_VERIFIED_CODE_KEY_PREFIX +mailNumber,captcha);

        LambdaQueryWrapper<User> userAuthQueryWrapper = new LambdaQueryWrapper<>();
        userAuthQueryWrapper.eq(User::getMailNumber,mailNumber);
        User user = userMapper.selectOne(userAuthQueryWrapper);
        if(user==null){
            throw new BusinessException(UserErrorCode.USER_INFO_NOT_FOUND);
        }

        return processLoginSuccess(user, true);
    }

    @Override
    public UserAuthBO loginByPhoneNumber(PhoneNumberLoginRequest phoneNumberLoginRequest) {
        // 1.校验参数
        String phoneNumber = phoneNumberLoginRequest.getPhoneNumber();
        String captcha = phoneNumberLoginRequest.getCaptcha();
        if(StrUtil.isBlank(phoneNumber)){
            throw new BusinessException(UserErrorCode.PARAM_NULL);
        }

        if(StrUtil.isBlank(captcha)){
            throw new BusinessException(UserErrorCode.VERIFIED_CODE_NULL);
        }

        // 2.校验验证码
        checkCaptcha(LOGIN_PHONE_VERIFIED_CODE_KEY_PREFIX +phoneNumber,captcha);

        // 3.查用户
        LambdaQueryWrapper<User> userAuthQueryWrapper = new LambdaQueryWrapper<>();
        userAuthQueryWrapper.eq(User::getPhoneNumber,phoneNumber);
        User user = userMapper.selectOne(userAuthQueryWrapper);

        if(user==null){
            throw new BusinessException(UserErrorCode.USER_INFO_NOT_FOUND);
        }
        // 4.执行统一登录逻辑
        return processLoginSuccess(user, false);
    }

    @Override
    public UserAuthBO adminLoginByPhoneNumber(PhoneNumberLoginRequest phoneNumberLoginRequest) {
        String phoneNumber = phoneNumberLoginRequest.getPhoneNumber();
        String captcha = phoneNumberLoginRequest.getCaptcha();
        if(StrUtil.isBlank(phoneNumber)){
            throw new BusinessException(UserErrorCode.PARAM_NULL);
        }

        if(StrUtil.isBlank(captcha)){
            throw new BusinessException(UserErrorCode.VERIFIED_CODE_NULL);
        }

        checkCaptcha(LOGIN_PHONE_VERIFIED_CODE_KEY_PREFIX +phoneNumber,captcha);

        LambdaQueryWrapper<User> userAuthQueryWrapper = new LambdaQueryWrapper<>();
        userAuthQueryWrapper.eq(User::getPhoneNumber,phoneNumber);
        User user = userMapper.selectOne(userAuthQueryWrapper);

        if(user==null){
            throw new BusinessException(UserErrorCode.USER_INFO_NOT_FOUND);
        }
        return processLoginSuccess(user, true);
    }


    @Override
    public CaptchaResponse getCaptcha() {
        // 1. 生成图形验证码 (宽130, 高48, 4位, 干扰线20)
        LineCaptcha lineCaptcha = cn.hutool.captcha.CaptchaUtil.createLineCaptcha(130, 48, 4, 20);
        // 2. 生成唯一标识 (UUID)
        String verifyKey = IdUtil.simpleUUID();
        // 3. 存入 Redis
        String redisKey = CAPTCHA_KEY_PREFIX + verifyKey;
        stringRedisTemplate.opsForValue().set(redisKey, lineCaptcha.getCode(), 60, TimeUnit.SECONDS);
        // 4. 组装返回
        return CaptchaResponse.builder()
                .verifyKey(verifyKey)
                .base64Img(lineCaptcha.getImageBase64Data())
                .build();
    }

    /**
     * 阿里云短信服务（测试模板）
     * @param phoneNumber 电话号码
     */
    @Override
    public void sendPhoneVerificationCode(String phoneNumber,Integer type) {
        String code = String.valueOf(RandomUtil.randomInt(1000, 9999));

        // 1. 根据 type 决定 Redis 前缀 和 短信模版
        String redisPrefix;
        String templateCode;

        if (type == 0) {
            // 场景：登录
            redisPrefix = LOGIN_PHONE_VERIFIED_CODE_KEY_PREFIX;
            templateCode = "SMS_154950909";
        } else {
            // 场景：重置密码
            redisPrefix = RESET_PHONE_VERIFIED_CODE_KEY_PREFIX;
            templateCode = "SMS_154950909";
        }

        // 2. 发送短信
        SendSmsRequest smsRequest = new SendSmsRequest();
        smsRequest.setSignName("阿里云短信测试"); // 签名
        smsRequest.setPhoneNumbers(phoneNumber);
        smsRequest.setTemplateCode(templateCode); // 动态切换模版
        smsRequest.setTemplateParam("{\"code\":\"" + code + "\"}");

        try {
            SendSmsResponse response = smsClient.sendSms(smsRequest);
            if ("OK".equals(response.getBody().getCode())) {
                // 3. 存入 Redis (不查库，直接存)
                stringRedisTemplate.opsForValue().set(redisPrefix + phoneNumber, code, 5, TimeUnit.MINUTES);
            } else {
                // 打印日志或抛异常
                throw new RuntimeException("短信发送失败: " + response.getBody().getMessage());
            }
        } catch (Exception e) {
            throw new RuntimeException("短信服务异常", e);
        }
    }

    @Override
    public void sendMailVerificationCode(String mailNumber,Integer type) {
        String code = RandomUtil.randomNumbers(6);

        // 1. 根据 type 决定 Redis 前缀 和 邮件文案
        String redisPrefix;
        String subject;
        String content;

        if (type == 0) {
            // 场景：登录
            redisPrefix = LOGIN_MAIL_VERIFIED_CODE_KEY_PREFIX;
            subject = "【Bilibili】登录验证";
            content = "欢迎回到 Bilibili！您的登录验证码是：<b>" + code + "</b>，5分钟内有效。";
        } else {
            // 场景：重置密码
            redisPrefix = RESET_MAIL_VERIFIED_CODE_KEY_PREFIX;
            subject = "【Bilibili】安全提醒";
            content = "您正在进行重置密码操作，验证码是：<b>" + code + "</b>。如非本人操作，请忽略此邮件。";
        }

        // 2. 发送邮件
        try {
            SimpleMailMessage message = new SimpleMailMessage(); // 如果要发 HTML 用 MimeMessage
            message.setFrom(nickname + "<" + sender + ">");
            message.setTo(mailNumber);
            message.setSubject(subject);
            message.setText(content); // 这里只是纯文本，SimpleMailMessage 不支持 HTML 标签，HTML 需要用 MimeMessageHelper
            mailSender.send(message);

            // 3. 存入 Redis
            stringRedisTemplate.opsForValue().set(redisPrefix + mailNumber, code, 5, TimeUnit.MINUTES);
        } catch (Exception e) {
            throw new RuntimeException("邮件服务异常", e);
        }
    }

    @Override
    public void destroyShortToken(String shortToken){
        // 判空：防止用户没传 Token 或者 Token 格式不对
        if (StrUtil.isNotBlank(shortToken)) {
            // 如果你的 Token 带 "Bearer " 前缀，记得去掉，例如：
            // shortToken = shortToken.replace("Bearer ", "");

            try {
                // 1. 解析 Token 获取过期时间 (Expiration Time)
                Claims claims = JwtUtil.getClaimsFromToken(shortToken);
                Date expiration = claims.getExpiration();

                // 2. 计算剩余存活时间 (TTL) = 过期时间 - 当前时间
                long ttl = expiration.getTime() - System.currentTimeMillis();

                // 3. 只有当 Token 还没过期时，才需要加入黑名单
                if (ttl > 0) {
                    // Key 建议格式: userservice:blacklist:<token>
                    String blacklistKey = AuthConstant.JWT_SHORT_TOKEN_BLACKLIST_PREFIX + shortToken;

                    // 🔥 关键：设置 Redis 过期时间 = Token 的剩余时间
                    // 这样 Redis 会自动把过期的黑名单删掉，不占内存
                    stringRedisTemplate.opsForValue().set(blacklistKey, "1", ttl, TimeUnit.MILLISECONDS);
                }
            } catch (Exception e) {
                // 解析失败说明 Token 本身就是坏的或已过期，不用管，直接忽略
                log.warn("Logout token parse error: {}", e.getMessage());
            }
        }
    }

    /**
     * 统一处理：查用户信息 -> 拼头像 -> 生成Token -> 组装BO
     */
    private UserAuthBO processLoginSuccess(User user, boolean adminOnly) {
        // 1. 校验用户是否被封禁 (可选，建议加上)
        // 建议改为：
        if (AuthRole.BANNED == user.getRole()) {
            // 检查是否临时封禁已过期
            if (user.getBanExpireTime() != null && LocalDateTime.now().isAfter(user.getBanExpireTime())) {
                // 临时封禁已过期，自动解封
                user.setRole(AuthRole.USER);
                user.setBanReason(null);
                user.setBanExpireTime(null);
                userMapper.updateById(user);
            } else {
                throw new BusinessException(UserErrorCode.USER_ACCOUNT_BANNED, "账号已被封禁");
            }
        }

        if (adminOnly && user.getRole() != AuthRole.ADMIN) {
            throw new BusinessException(UserErrorCode.ADMIN_LOGIN_FORBIDDEN);
        }

        // 2. 查询基础信息
        LambdaQueryWrapper<UserInfo> infoWrapper = new LambdaQueryWrapper<>();
        infoWrapper.eq(UserInfo::getUserId, user.getId());
        UserInfo userInfo = userInfoMapper.selectOne(infoWrapper);
        if(userInfo == null){
            throw new BusinessException(UserErrorCode.USER_INFO_NOT_FOUND);
        }

        // 3. 生成 Token & 返回
        return UserAuthBO.builder()
                .uid(user.getUid())
                .nickName(userInfo.getNickName())
                .avatar(ObjectStorageUrlUtil.generateAvatarUrl(userInfo.getAvatar())) //
                .accessToken(JwtUtil.generateShortToken(user.getId(), user.getRole()))
                .refreshToken(JwtUtil.generateLongToken(user.getId(), user.getRole()))
                .build();
    }

    /**
     * 通用验证码校验
     */
    public void checkCaptcha(String redisKey, String inputCaptcha) {
        String code = stringRedisTemplate.opsForValue().get(redisKey);
        if (code == null || !code.equals(inputCaptcha)) {
            throw new BusinessException(UserErrorCode.VERIFIED_CODE_NOT_MATCH);
        }
        // 验证通过立即删除 (防重放)
        stringRedisTemplate.delete(redisKey);
    }

}

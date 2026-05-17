package ljl.bilibili.userservice.controller.auth;
import cn.hutool.core.util.StrUtil;
import com.aliyuncs.exceptions.ClientException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.userservice.enums.UserErrorCode;
import ljl.bilibili.userservice.model.bo.UserAuthBO;
import ljl.bilibili.userservice.model.request.auth.*;
import ljl.bilibili.userservice.model.response.auth.CaptchaResponse;
import ljl.bilibili.userservice.model.response.auth.UserAuthResponse;
import ljl.bilibili.userservice.properties.JwtCookieProperties;
import ljl.bilibili.userservice.service.auth.LoginService;
import ljl.bilibili.userservice.service.auth.PasswordResetService;
import ljl.bilibili.userservice.service.auth.RegisterService;
import ljl.bilibili.constant.AuthConstant;
import ljl.bilibili.enums.roles.AuthRole;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.util.JwtUtil;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;


import static ljl.bilibili.constant.AuthConstant.JWT_USER_ROLE;
import static ljl.bilibili.constant.AuthConstant.JWT_USER_IDENTITY;
import static ljl.bilibili.util.JwtUtil.*;

@RestController
@RequestMapping("/api/v1/auth")
@Slf4j
@Api("认证模块-用户登录注册退出验证码相关")
public class AuthController {
    @Resource
    private LoginService loginService;
    @Resource
    private RegisterService registerService;
    @Resource
    private PasswordResetService passwordResetService;
    @Resource
    private JwtCookieProperties jwtCookieProperties;

    @ApiOperation("用户注册")
    @PostMapping("/register")
    public Result<UserAuthResponse> register(@RequestBody @Validated RegisterRequest registerRequest, HttpServletResponse response) {
        return buildAuthResponse(registerService.register(registerRequest),response);
    }

    @ApiOperation("邮箱验证码登录")
    @PostMapping("/mailLogin")
    public Result<UserAuthResponse> loginByEmail(@RequestBody @Validated MailNumberLoginRequest mailNumberLoginRequest, HttpServletResponse response) {
        return buildAuthResponse(loginService.loginByEmail(mailNumberLoginRequest),response);
    }

    @ApiOperation("密码登录")
    @PostMapping("/passwordLogin")
    public Result<UserAuthResponse> loginByPassword(@RequestBody @Validated PasswordLoginRequest request, HttpServletResponse response) {
        return buildAuthResponse(loginService.loginByPassword(request),response);
    }

    @ApiOperation("手机号验证码登录")
    @PostMapping("/phoneNumberLogin")
    public Result<UserAuthResponse> loginByPhoneNumber(@RequestBody @Validated PhoneNumberLoginRequest phoneNumberLoginRequest, HttpServletResponse response) {
        return buildAuthResponse(loginService.loginByPhoneNumber(phoneNumberLoginRequest),response);
    }

    @ApiOperation("管理员邮箱验证码登录")
    @PostMapping("/admin/mailLogin")
    public Result<UserAuthResponse> adminLoginByEmail(@RequestBody @Validated MailNumberLoginRequest request, HttpServletResponse response) {
        return buildAdminAuthResponse(loginService.adminLoginByEmail(request), response);
    }

    @ApiOperation("管理员密码登录")
    @PostMapping("/admin/passwordLogin")
    public Result<UserAuthResponse> adminLoginByPassword(@RequestBody @Validated PasswordLoginRequest request, HttpServletResponse response) {
        return buildAdminAuthResponse(loginService.adminLoginByPassword(request), response);
    }

    @ApiOperation("管理员手机号验证码登录")
    @PostMapping("/admin/phoneNumberLogin")
    public Result<UserAuthResponse> adminLoginByPhoneNumber(@RequestBody @Validated PhoneNumberLoginRequest request, HttpServletResponse response) {
        return buildAdminAuthResponse(loginService.adminLoginByPhoneNumber(request), response);
    }

    @ApiOperation("密码重置")
    @PostMapping("/passwordReset")
    public Result<Void> passwordReset(@RequestBody @Validated PasswordResetRequest request){
        passwordResetService.passwordReset(request);
        return Result.success();
    }

    /**
     * 刷新token
     */
    @ApiOperation("token刷新")
    @PostMapping("/refreshToken")
    public Result<Boolean> refreshToken(@CookieValue(name = AuthConstant.JWT_LONG_TOKEN_HEADER, required = false) String longToken,
                                        HttpServletResponse response) {
        AuthRole role = refreshByLongToken(longToken, response, AuthConstant.JWT_SHORT_TOKEN_HEADER, AuthConstant.JWT_LONG_TOKEN_HEADER);
        if (role == null) {
            throw new BusinessException(UserErrorCode.LOGIN_EXPIRED);
        }
        return Result.success(true);
    }

    @ApiOperation("管理员token刷新")
    @PostMapping("/admin/refreshToken")
    public Result<Boolean> adminRefreshToken(
            @CookieValue(name = AuthConstant.JWT_ADMIN_LONG_TOKEN_HEADER, required = false) String longToken,
            HttpServletResponse response) {
        AuthRole role = refreshByLongToken(longToken, response, AuthConstant.JWT_ADMIN_SHORT_TOKEN_HEADER, AuthConstant.JWT_ADMIN_LONG_TOKEN_HEADER);
        if (role != AuthRole.ADMIN) {
            throw new BusinessException(UserErrorCode.ADMIN_LOGIN_FORBIDDEN);
        }
        return Result.success(true);
    }

    @ApiOperation("获取图片验证码")
    @GetMapping("/captcha")
    public Result<CaptchaResponse> getCaptcha() {
        return Result.success(loginService.getCaptcha());
    }

    @ApiOperation("获取手机验证码")
    @GetMapping("/phoneNumberVerifiedCode")
    public Result<Void> sendPhoneNumberVerifiedCode(@RequestParam String phoneNumber,@RequestParam Integer type) throws ClientException {
        loginService.sendPhoneVerificationCode(phoneNumber,type);
        return Result.success();
    }

    @ApiOperation("获取邮箱验证码")
    @GetMapping("/mailNumberVerifiedCode")
    public Result<Void> sendMailVerifiedCode(@RequestParam String mailNumber,@RequestParam Integer type) {
        loginService.sendMailVerificationCode(mailNumber,type);
        return Result.success();
    }

    @ApiOperation("退出登录")
    @GetMapping("/logout")
    public Result<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        clearTokenCookie(response, AuthConstant.JWT_LONG_TOKEN_HEADER);
        loginService.destroyShortToken(request.getHeader(AuthConstant.JWT_SHORT_TOKEN_HEADER));
        return Result.success();
    }

    @ApiOperation("管理员退出登录")
    @GetMapping("/admin/logout")
    public Result<Void> adminLogout(HttpServletRequest request, HttpServletResponse response) {
        clearTokenCookie(response, AuthConstant.JWT_ADMIN_LONG_TOKEN_HEADER);
        loginService.destroyShortToken(request.getHeader(AuthConstant.JWT_ADMIN_SHORT_TOKEN_HEADER));
        return Result.success();
    }

    private Result<UserAuthResponse> buildAuthResponse(UserAuthBO userAuthBO,HttpServletResponse response){
        setTokens(userAuthBO.getAccessToken(), userAuthBO.getRefreshToken(), response, AuthConstant.JWT_SHORT_TOKEN_HEADER, AuthConstant.JWT_LONG_TOKEN_HEADER);
        return Result.success(UserAuthResponse.builder()
                .uid(userAuthBO.getUid())
                .avatar(userAuthBO.getAvatar())
                .nickName(userAuthBO.getNickName())
                .build());
    }

    private Result<UserAuthResponse> buildAdminAuthResponse(UserAuthBO userAuthBO, HttpServletResponse response) {
        setTokens(
                userAuthBO.getAccessToken(),
                userAuthBO.getRefreshToken(),
                response,
                AuthConstant.JWT_ADMIN_SHORT_TOKEN_HEADER,
                AuthConstant.JWT_ADMIN_LONG_TOKEN_HEADER
        );
        return Result.success(UserAuthResponse.builder()
                .uid(userAuthBO.getUid())
                .avatar(userAuthBO.getAvatar())
                .nickName(userAuthBO.getNickName())
                .build());
    }

    private void setTokens(String shortToken, String longToken, HttpServletResponse response, String shortHeader, String longCookieName){
        // 1. 设置短token
        response.addHeader(shortHeader, shortToken);
        // 2. 设置 Cookie (长 Token)
        ResponseCookie cookie = ResponseCookie.from(longCookieName, longToken)
                .httpOnly(jwtCookieProperties.getHttpOnly()) // true
                .path("/")
                .maxAge(jwtCookieProperties.getMaxAge()) // 直接传 long 秒数
                // .sameSite("Lax") // 🔥 防 CSRF 关键设置
                // .secure(true) // 生产环境开启 HTTPS
                .build();
        // 注意：ResponseCookie 需要通过 Header 写入
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearTokenCookie(HttpServletResponse response, String longCookieName) {
        ResponseCookie cookie = ResponseCookie.from(longCookieName, "")
                .httpOnly(true)
                .path("/")
                .maxAge(0)
                .sameSite("Lax")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private AuthRole refreshByLongToken(String longToken, HttpServletResponse response, String shortHeader, String longCookieName) {
        if (StrUtil.isBlank(longToken) || !JwtUtil.validateToken(longToken)) {
            throw new BusinessException(UserErrorCode.LOGIN_EXPIRED);
        }
        Claims claims = getClaimsFromToken(longToken);
        String uid = claims.get(JWT_USER_IDENTITY, String.class);
        Long userId = IdUtil.decode(uid);

        String roleCode = claims.get(JWT_USER_ROLE, String.class);
        AuthRole role = AuthRole.getByCode(roleCode);
        if (role == null) {
            throw new JwtException("Token中的角色无效");
        }

        setTokens(generateShortToken(userId, role), generateLongToken(userId, role), response, shortHeader, longCookieName);
        return role;
    }
}

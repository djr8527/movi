package ljl.bilibili.userservice.enums;

import ljl.bilibili.enums.IResultCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum UserErrorCode implements IResultCode {
    USER_NOT_FOUND(20101, "用户不存在"),
    USER_PASSWORD_ERROR(20102, "用户名或密码错误"),
    USER_BANNED(20103, "账号已被冻结"),
    USER_ALREADY_EXISTED(20104, "用户已存在"),
    PASSWORD_NOT_MATCH(20105,"密码有误"),
    VERIFIED_CODE_NULL(20106,"验证码为空"),
    PARAM_NULL(20107, "手机号或邮箱不能为空"),
    VERIFIED_CODE_NOT_MATCH(20108,"验证码错误"),
    USER_INFO_NOT_FOUND(20109,"用户基础信息未找到"),
    USER_ACCOUNT_BANNED(20110, "账号已被封禁"),
    LOGIN_EXPIRED(20111,"登录过期"),
    NOT_ALLOW_FOLLOW(20112,"禁止关注"),
    FOLLOW_ID_NULL(20113,"关注/取关id为空"),
    ALREADY_FOLLOW(20114,"已经关注过该用户"),
    ADMIN_LOGIN_FORBIDDEN(20115, "非管理员账号不可登录后台"),
    USER_ROLE_INVALID(20116, "用户状态参数非法"),
    ;

    private final Integer code;
    private final String msg;
}

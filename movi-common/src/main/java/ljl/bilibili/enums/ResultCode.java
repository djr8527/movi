package ljl.bilibili.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum ResultCode implements IResultCode { // 实现之前的统一接口
    // --- 成功 ---
    SUCCESS(200, "操作成功"),

    // --- 通用错误 ---
    FAILURE(500, "业务异常"), // 通用兜底

    // --- 客户端错误 (4xx) ---
    PARAM_ERROR(400, "参数校验失败"),
    UN_AUTHORIZED(401, "未登录或Token已过期"),
    FORBIDDEN(403, "没有相关权限"),
    NOT_FOUND(404, "接口不存在"),
    METHOD_NOT_SUPPORTED(405, "请求方法不支持"),

    // --- 服务端错误 (5xx) ---
    SYSTEM_ERROR(9999, "系统繁忙，请稍后重试"); // 对外统一的系统故障码

    private final Integer code;
    private final String msg;
}

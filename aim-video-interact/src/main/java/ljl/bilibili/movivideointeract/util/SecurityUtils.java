package ljl.bilibili.movivideointeract.util;

import javax.servlet.http.HttpServletRequest;

import ljl.bilibili.context.UserContext;
import ljl.bilibili.enums.BusinessCode;
import ljl.bilibili.exception.BusinessException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 安全及Web请求工具类
 */
public class SecurityUtils {

    /**
     * 获取当前登录用户ID (不强制登录)
     * @return userId 或 null
     */
    public static Long getUserIdOrNull() {
        return UserContext.getUserId();
    }

    /**
     * 获取当前登录用户ID (强制登录)
     * @throws BusinessException 未登录抛出异常
     */
    public static Long requireUserId() {
        return requireUserId(true);
    }

    /**
     * 获取当前登录用户ID,是否需要抛异常 (强制登录)
     * @throws BusinessException 未登录抛出异常
     */
    public static Long requireUserId(boolean needEx) {
        Long userId = UserContext.getUserId();
        if (userId == null && needEx) {
            // 这里建议统一引用你的业务异常定义
            throw new BusinessException(BusinessCode.NOT_LOGIN);
        }
        return userId;
    }

    /**
     * 自动从上下文中获取请求对象并提取IP
     */
    public static String getClientIp() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return "unknown";
        }
        HttpServletRequest request = attributes.getRequest();

        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        // 多个代理时取第一个IP
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip;
    }
}
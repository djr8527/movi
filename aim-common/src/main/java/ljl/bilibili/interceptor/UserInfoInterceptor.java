package ljl.bilibili.interceptor;

import cn.hutool.core.util.StrUtil;
import ljl.bilibili.constant.AuthConstant;
import ljl.bilibili.context.UserContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * 从请求头中解析出用户的uid以及role，放在UserContext中（Threadlocal中）
 */
@Component
public class UserInfoInterceptor implements HandlerInterceptor {

    // 假设你在 application-dev.yml 中配置了 spring.profiles.active=dev
// 建议默认给 "prod"，防止配置缺失导致安全漏洞
    @Value("${spring.profiles.active:prod}")
    private String[] activeProfiles;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 检查当前环境是否包含 dev 或 test
        boolean isDevOrTest = false;
        if (activeProfiles != null) {
            for (String profile : activeProfiles) {
                if ("dev".equals(profile) || "test".equals(profile)) {
                    isDevOrTest = true;
                    break;
                }
            }
        }
        // 开后门逻辑
        if (isDevOrTest) {
            String testUserId = request.getHeader("Test-User-Id");
            if (StrUtil.isNotBlank(testUserId)) {
                UserContext.setUserId(Long.parseLong(testUserId));
                return true;
            }
        }

        // 从header获取从网关透传过来的userid
        String identity = request.getHeader(AuthConstant.REQUEST_HEADER_USER_IDENTITY);
        String userRole = request.getHeader(AuthConstant.REQUEST_HEADER_USER_ROLE);
        if(StrUtil.isNotBlank(identity)){
            long userId = Long.parseLong(identity);
            // 用户信息存在
            UserContext.setUserId(userId);
            UserContext.setUserRole(userRole);
        }

        // 某些路径是公开的,可以直接放行
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        // 清理米避免内存泄漏
        // Tomcat线程池是复用的,避免其他人获取到此线程的用户信息
        UserContext.remove();
    }
}

package ljl.bilibili.interceptor;

import ljl.bilibili.constant.AuthConstant;
import ljl.bilibili.context.UserContext;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.springframework.stereotype.Component;

/**
 * Feign 拦截器：自动将当前用户身份透传到下游服务
 * 从 UserContext（ThreadLocal）中取出 userId 和 role，放入 Feign 请求头
 * 下游服务的 UserInfoInterceptor 会从请求头中解析并还原到 UserContext
 *
 * 由 FeignSupportHeaderConfig 注册为 Bean
 */
@Component
public class FeignUserContextInterceptor implements RequestInterceptor {
    @Override
    public void apply(RequestTemplate template) {
        Long userId = UserContext.getUserId();
        if(userId!=null){
            template.header(AuthConstant.REQUEST_HEADER_USER_IDENTITY, String.valueOf(userId));
        }
        String role = UserContext.getUserRole();
        if(role!=null){
            template.header(AuthConstant.REQUEST_HEADER_USER_ROLE, role);
        }
    }
}

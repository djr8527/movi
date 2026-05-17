package ljl.bilibili.config;

import ljl.bilibili.interceptor.GatewayCheckInterceptor;
import ljl.bilibili.interceptor.UserInfoInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import javax.annotation.Resource;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Resource
    private UserInfoInterceptor userInfoInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 网关校验防止绕行
        registry.addInterceptor(new GatewayCheckInterceptor())
                .addPathPatterns("/**")
                .order(0);
        // 采集户信息
        registry.addInterceptor(userInfoInterceptor)
                .addPathPatterns("/**")
                .order(1);

    }
}

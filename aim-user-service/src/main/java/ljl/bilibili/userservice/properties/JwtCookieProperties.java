package ljl.bilibili.userservice.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@ConfigurationProperties(prefix = "my-config.jwt.cookie")
@Component
public class JwtCookieProperties {
    // 只有这些属性是需要在不同环境(Dev/Prod)变化的
    private Integer maxAge = 7 * 24 * 60 * 60; // 默认7天
    private Boolean httpOnly = true;
    private Boolean secure = false; // 本地开发false，生产环境true
    private String domain; // 本地不填，生产填 .bilibili.com
}

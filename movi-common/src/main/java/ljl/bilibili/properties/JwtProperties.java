package ljl.bilibili.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "my-config.jwt") // 对应 yml 中的前缀
public class JwtProperties {
    /**
     * 密钥
     */
    private String secretKey;

    /**
     * 长token过期时间(毫秒)
     */
    private Long long_token_expiration = 30*24*60*60*1000L;

    /**
     * 短token过期时间(毫秒)
     */
    private Long short_token_expiration = 30*60*1000L;
}

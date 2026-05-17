package ljl.bilibili.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "my-config.id-salt")
public class IdSaltProperties {
    private String secret;
    private Integer minLength;
}

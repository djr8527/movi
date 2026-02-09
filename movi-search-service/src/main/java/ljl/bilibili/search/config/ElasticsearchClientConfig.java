package ljl.bilibili.search.config;

import ljl.bilibili.search.config.properties.ElasticsearchClientProperties;
import lombok.extern.slf4j.Slf4j;
import org.apache.http.HttpHost;
import org.apache.http.impl.nio.reactor.IOReactorConfig;
import org.elasticsearch.client.RequestOptions;
import org.elasticsearch.client.RestClient;
import org.elasticsearch.client.RestHighLevelClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.elasticsearch.ElasticsearchProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Elasticsearch RestHighLevelClient配置
 */
@Configuration
@Slf4j
public class ElasticsearchClientConfig {


    private final ElasticsearchClientProperties properties;

    public ElasticsearchClientConfig(ElasticsearchClientProperties properties) {
        this.properties = properties;
    }
    @Bean
    @ConditionalOnMissingBean(RestHighLevelClient.class)
    public RestHighLevelClient restHighLevelClient() throws Exception {
        // 参数校验
        if (properties == null || properties.getHosts().isEmpty()) {
            throw new IllegalStateException("Elasticsearch hosts must be configured");
        }

        // 构建客户端
        HttpHost[] hosts = properties.getHosts().stream()
                .map(HttpHost::create)
                .toArray(HttpHost[]::new);

        RestHighLevelClient client = new RestHighLevelClient(
                RestClient.builder(hosts)
                        .setHttpClientConfigCallback(builder ->
                                builder.setDefaultIOReactorConfig(
                                        IOReactorConfig.custom().setIoThreadCount(8).build()))
                        .setRequestConfigCallback(builder ->
                                builder.setConnectTimeout(30_000).setSocketTimeout(60_000))
        );

        // 有限次重试（3次）
        int maxAttempts = 3;
        for (int i = 1; i <= maxAttempts; i++) {
            try {
                if (client.ping(RequestOptions.DEFAULT)) {
                    log.info("Elasticsearch connected successfully");
                    return client;
                }
            } catch (Exception e) {
                if (i == maxAttempts) {
                    client.close(); // 最终失败时释放资源
                    throw new IllegalStateException("Failed to connect to Elasticsearch after " + maxAttempts + " attempts", e);
                }
                log.warn("Elasticsearch connection failed (attempt {}/{}), retrying in 5s...", i, maxAttempts);
                TimeUnit.SECONDS.sleep(5);
            }
        }
        return client; // 理论上不会执行到此处
    }
}

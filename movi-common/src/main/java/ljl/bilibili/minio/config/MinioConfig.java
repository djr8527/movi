package ljl.bilibili.minio.config;
import io.minio.MinioAsyncClient;
import io.minio.MinioClient;
import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.minio.util.CustomMinioClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@Slf4j
@EnableConfigurationProperties(MinioProperties.class)
public class MinioConfig {

    @Autowired
    private MinioProperties minioProperties;

    /**
     * 配置用于分片上传的Minio连接客户端
     */
    @Bean
    public MinioClient minioClient() {
        try {
            return MinioClient.builder()
                    .endpoint(minioProperties.getEndpoint())
                    .credentials(minioProperties.getAccessKey(), minioProperties.getSecretKey())
                    .build();
        } catch (Exception e){
            log.error("minio客户端连接失败",e);
        }
        return null;
    }

    /**
     * 配置用于分片上传的Minio连接客户端
     */
    @Bean
    public CustomMinioClient customMinioClient(){
        try{
            MinioAsyncClient client = MinioAsyncClient.builder()
                    .endpoint(minioProperties.getEndpoint())
                    .credentials(minioProperties.getAccessKey(), minioProperties.getSecretKey())
                    .build();
            return new CustomMinioClient(client);
        } catch (Exception e) {
            log.error("分片上传的minio客户端连接失败",e);
        }
        return null;
    }
}

package ljl.bilibili.gateway;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.context.annotation.ComponentScan;

@EnableDiscoveryClient
@ComponentScan({"ljl.bilibili.gateway", "ljl.bilibili.util", "ljl.bilibili.properties"})
@SpringBootApplication(exclude = {DataSourceAutoConfiguration.class})
public class GateWayApplication {
    public static void main(String[] args) {
        // 禁用 Nacos gRPC，强制使用 HTTP
        SpringApplication.run(GateWayApplication.class,args);
    }
}

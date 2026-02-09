package ljl.bilibili.gateway;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;

// @EnableFeignClients(basePackages = "ljl.bilibili.client")
// @MapperScan(basePackages = "ljl.bilibili.mapper")
@ComponentScan("ljl.bilibili.gateway.*")
@SpringBootApplication(exclude = {DataSourceAutoConfiguration.class})
public class GateWayApplication {
    public static void main(String[] args) {
        SpringApplication.run(GateWayApplication.class,args);
    }
}

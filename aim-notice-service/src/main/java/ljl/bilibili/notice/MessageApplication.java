package ljl.bilibili.notice;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@EnableDiscoveryClient
// @EnableFeignClients(basePackages = "ljl.bilibili.api.client")
@MapperScan(basePackages = {"ljl.bilibili.movicommonmq.mapper","ljl.bilibili.notice.mapper"})
@ComponentScan(basePackages = "ljl.*")
public class MessageApplication {
    public static void main(String[] args) {
        // 禁用 Nacos gRPC，强制使用 HTTP
        SpringApplication.run(MessageApplication.class,args);
    }
}

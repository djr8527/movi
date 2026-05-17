package ljl.bilibili.userservice;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@EnableDiscoveryClient
@ComponentScan(basePackages = {"ljl.*"})
@MapperScan(basePackages = {"ljl.bilibili.userservice.mapper", "ljl.bilibili.movicommonmq.mapper"})
@EnableFeignClients(basePackages = "ljl.bilibili.api.client")
public class UserServiceApplication {

    public static void main(String[] args) {
        // 禁用 Nacos gRPC，强制使用 HTTP

        SpringApplication.run(UserServiceApplication.class, args);
    }
}

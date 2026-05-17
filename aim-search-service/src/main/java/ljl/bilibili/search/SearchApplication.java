package ljl.bilibili.search;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "ljl.bilibili.api.client")
@MapperScan(basePackages = {"ljl.bilibili.search.mapper","ljl.bilibili.movicommonmq.mapper"})
@ComponentScan(basePackages = "ljl.*")
public class SearchApplication {
    public static void main(String[] args) {
        // 禁用 Nacos gRPC，强制使用 HTTP
        SpringApplication.run(SearchApplication.class,args);
    }
}

package ljl.bilibili.movivideointeract;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@MapperScan(basePackages = {"ljl.bilibili.movivideointeract.mapper","ljl.bilibili.movicommonmq.mapper"})
@EnableFeignClients(basePackages = "ljl.bilibili.movivideointeract.client")
@ComponentScan(basePackages = {"ljl.*","ljl.bilibili.util","ljl.bilibili.interceptor"})
public class MoviVideoInteractApplication {
    public static void main(String[] args) {
        SpringApplication.run(MoviVideoInteractApplication.class, args);
    }
}

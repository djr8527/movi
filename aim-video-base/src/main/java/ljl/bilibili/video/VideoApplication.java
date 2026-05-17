package ljl.bilibili.video;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@EnableDiscoveryClient
@MapperScan(basePackages = {"ljl.bilibili.video.mapper","ljl.bilibili.movicommonmq.mapper"})
@ComponentScan(basePackages = {"ljl.*","ljl.bilibili.util"})
public class VideoApplication {
    public static void main(String[] args) {

        // System.setProperty("rocketmq.client.logUseSlf4j", "true");
        SpringApplication.run(VideoApplication.class,args);
    }
}

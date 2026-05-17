package ljl.bilibili.transcode;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@ComponentScan(basePackages = "ljl.*")
@MapperScan(basePackages = {"ljl.bilibili.transcode.mapper","ljl.bilibili.movicommonmq.mapper"})
public class TranscodeApplication {

    public static void main(String[] args) {
        SpringApplication.run(TranscodeApplication.class, args);
    }

}

package ljl.bilibili.video.client;

import ljl.bilibili.model.dto.UserInfoDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;

@FeignClient(name = "userservice-service",url="http://localhost:40000",path = "/inner/user")
@Component
public interface UserClient {
    @GetMapping("/getUserInfo")
    UserInfoDTO getUserInfo(String uid);
}

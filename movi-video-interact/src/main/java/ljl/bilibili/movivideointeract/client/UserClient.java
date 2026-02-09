package ljl.bilibili.movivideointeract.client;

import ljl.bilibili.model.dto.UserStatDTO;
import ljl.bilibili.movivideointeract.model.dto.UserInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;
import java.util.Map;

@FeignClient(name = "user-service", url = "http://localhost:40000", path = "/inner/usercenter")
@Component
public interface UserClient {
    @PostMapping("/updateUserStat")
    void updateUserStat(@RequestBody UserStatDTO userStatDTO);

    @PostMapping("/getUserInfo/batch")
    Map<Long,UserInfo> getUserInfoBatch(@RequestBody List<Long> userIds);
}

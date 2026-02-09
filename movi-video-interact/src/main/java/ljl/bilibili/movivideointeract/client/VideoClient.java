package ljl.bilibili.movivideointeract.client;

import ljl.bilibili.movivideointeract.model.dto.VideoInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "video-service", url = "http://localhost:10201", path = "/inner/video")
@Component
public interface VideoClient {
    @GetMapping("/getAuthorId/{videoId}")
    Long getAuthorId(@PathVariable Long videoId);
    @GetMapping("/getVideoInfo/{videoId}")
    VideoInfo getVideoInfo(@PathVariable Long videoId);
}

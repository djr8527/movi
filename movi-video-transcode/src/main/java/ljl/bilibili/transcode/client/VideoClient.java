package ljl.bilibili.transcode.client;

import ljl.bilibili.enums.status.TranscodeStatus;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "video-service",url = "http://localhost:10201",path = "/inner/video")
@Component
public interface VideoClient {

    @PostMapping("/update-transcode-status")
    Boolean updateTranscodeStatus(@RequestParam String fileMd5,
                                  @RequestParam TranscodeStatus status);
}

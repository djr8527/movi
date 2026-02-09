package ljl.bilibili.video.controller.inner;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.video.entity.VideoInfoEntity;
import ljl.bilibili.video.mapper.VideoInfoMapper;
import ljl.bilibili.video.service.UploadAndEditService;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/inner/video")
public class InnerVideoController {

    @Resource
    private UploadAndEditService uploadAndEditService;

    @Resource
    private VideoInfoMapper videoInfoMapper;

    @PostMapping("/update-transcode-status")
    Boolean updateTranscodeStatus(@RequestParam String fileMd5,
                                  @RequestParam TranscodeStatus status){
        return uploadAndEditService.updateTranscodeStatus(fileMd5,status);
    }

    @GetMapping("/getVideoInfo/{videoId}")
    Map<String, Object> getVideoInfo(@PathVariable Long videoId) {
        VideoInfoEntity entity = videoInfoMapper.selectById(videoId);
        if (entity == null) {
            return null;
        }
        Map<String, Object> result = new HashMap<>();
        result.put("videoId", entity.getId());
        result.put("videoTitle", entity.getName());
        result.put("videoCover", entity.getObjectKeyCover());
        result.put("videoUrl", entity.getObjectKeyHls());
        result.put("intro", entity.getIntro());
        result.put("authorId", entity.getUserId());
        result.put("length", entity.getLength());
        result.put("status", entity.getStatus() != null ? entity.getStatus().ordinal() : null);
        result.put("createTime", entity.getCreateTime());
        return result;
    }

    @GetMapping("/getAuthorId/{videoId}")
    Long getAuthorId(@PathVariable Long videoId) {
        VideoInfoEntity entity = videoInfoMapper.selectOne(
                new LambdaQueryWrapper<VideoInfoEntity>()
                        .eq(VideoInfoEntity::getId, videoId)
                        .select(VideoInfoEntity::getUserId)
        );
        return entity != null ? entity.getUserId() : null;
    }
}

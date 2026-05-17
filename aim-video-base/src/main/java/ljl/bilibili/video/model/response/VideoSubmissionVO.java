package ljl.bilibili.video.model.response;

import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.video.model.enums.VideoCategoryEnum;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class VideoSubmissionVO {
    private Long videoId;
    private String title;
    private String coverUrl;
    private VideoCategoryEnum category;
    private Integer duration;
    private TranscodeStatus transcodeStatus;
    private LocalDateTime createTime;
    private Long playCount;
    private Long likeCount;
    private Long commentCount;
    private Long collectCount;
}

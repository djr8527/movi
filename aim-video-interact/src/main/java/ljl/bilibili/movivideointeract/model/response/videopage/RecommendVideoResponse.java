package ljl.bilibili.movivideointeract.model.response.videopage;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class RecommendVideoResponse {
    private Long videoId;
    private String name;
    private String coverUrl;
    private String authorUid;
    private String authorName;
    private Integer length;
    private Long playCount;
    private Long danmakuCount;
    private LocalDateTime createTime;
}

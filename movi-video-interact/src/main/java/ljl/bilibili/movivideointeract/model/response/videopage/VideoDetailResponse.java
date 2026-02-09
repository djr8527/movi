package ljl.bilibili.movivideointeract.model.response.videopage;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class VideoDetailResponse {
    // 视频基本信息
    private Long videoId;
    private String name;
    private String intro;
    private String videoUrl;
    private String coverUrl;
    private Integer length;
    private LocalDateTime createTime;

    // 统计数据
    private Long playCount;
    private Long likeCount;
    private Long collectCount;
    private Long danmakuCount;
    private Long commentCount;

    // 用户交互状态
    private Boolean isLiked;
    private Boolean isCollected;

    // 作者信息
    private AuthorInfoResponse authorInfo;
}

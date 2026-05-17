package ljl.bilibili.search.model.response;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class VideoSearchVO {

    private Long videoId;
    private String title;
    private String description;
    private String category;
    private String authorUid;
    private String authorName;
    private String coverUrl;
    private Integer duration;
    private LocalDateTime publishTime;
    private Float hotScore;

    /** 以下字段从 Redis 补全 */
    private Integer playCount;
    private Integer likeCount;
    private Integer collectCount;
    private Integer danmakuCount;
    private Integer commentCount;
}

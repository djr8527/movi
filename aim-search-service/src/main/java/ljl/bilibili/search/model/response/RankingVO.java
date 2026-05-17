package ljl.bilibili.search.model.response;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class RankingVO {

    private Integer rank;
    private Long videoId;
    private String title;
    private String coverUrl;
    private String authorUid;
    private String authorName;
    private Integer duration;
    private LocalDateTime publishTime;
    private Double score;

    /** 以下字段从 Redis 补全 */
    private Integer playCount;
    private Integer likeCount;
    private Integer collectCount;
    private Integer danmakuCount;
    private Integer commentCount;
}

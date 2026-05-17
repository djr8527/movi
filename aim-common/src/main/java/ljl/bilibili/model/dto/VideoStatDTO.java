package ljl.bilibili.model.dto;

import lombok.Data;

@Data
public class VideoStatDTO {
    private Long videoId;
    private Long playCount;
    private Long likeCount;
    private Long commentCount;
    private Long collectCount;
}

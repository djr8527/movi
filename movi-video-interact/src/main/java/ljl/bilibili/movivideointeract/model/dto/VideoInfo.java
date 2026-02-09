package ljl.bilibili.movivideointeract.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class VideoInfo {
    private Long videoId;
    private String videoTitle;
    private String videoCover;
    private String videoUrl;
    private String intro;
    private String authorName;
    private Long authorId;
    private Integer length;
    private Integer status;
    private LocalDateTime createTime;
}

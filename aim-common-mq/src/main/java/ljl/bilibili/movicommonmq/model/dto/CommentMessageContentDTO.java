package ljl.bilibili.movicommonmq.model.dto;

import lombok.Data;

@Data
public class CommentMessageContentDTO {
    private String content;
    private Long videoId;
    private Long topId;
    private Long parentId;
}

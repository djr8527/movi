package ljl.bilibili.movivideointeract.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class LiteHotCacheInfo {
    private Long commentId;
    private Long likeCount;
    private Long commentCount;
    private LocalDateTime createTime;
}

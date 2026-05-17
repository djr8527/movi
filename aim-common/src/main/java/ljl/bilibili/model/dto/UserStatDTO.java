package ljl.bilibili.model.dto;

import lombok.Data;

@Data
public class UserStatDTO {
    private Long userId;
    private Long totalPlayCount;
    private Long totalLikeCount;
    private Long totalFavCount;
}

package ljl.bilibili.model.dto;

import lombok.Data;

@Data
public class UserInfoDTO {
    private Long userId;
    private String nickName;
    private String avatarUrl;
    private String signature;
}

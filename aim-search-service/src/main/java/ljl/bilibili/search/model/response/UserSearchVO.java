package ljl.bilibili.search.model.response;

import lombok.Data;

@Data
public class UserSearchVO {
    private String uid;
    private String nickname;
    private String intro;
    private String cover;
    private Integer fansCount;
    private Integer videoCount;

    /** 当前用户是否已关注 */
    private Boolean followed;
}

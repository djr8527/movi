package ljl.bilibili.userservice.model.response.self_center;

import lombok.Data;

import java.time.LocalDate;

@Data
public class UserProfileResponse {
    // === 1. 基础信息 (User Info) ===
    private UserInfo userInfo=new UserInfo();

    // === 2. 统计数据 (Stats) ===
    private Stats stats = new Stats();

    // === 3. 关系状态 (Relation - 仅看别人时有效) ===
    private Relation relation = new Relation();

    @Data
    public static class UserInfo{
        private String uid;          // 加密ID
        private String nickName;
        private String avatar;
        private String background;       // 主页背景图
        private String intro;    // 个性签名
        private LocalDate birth;
        private Integer gender;      // 0:保密 1:男 2:女
    }

    @Data
    public static class Stats{
        private Long followingCount; // 关注数
        private Long fansCount;      // 粉丝数
        private Long likeCount;      // 获赞数
        private Long playCount;      // 播放数
    }

    @Data
    public static class Relation{
        private Boolean isFollowed;  // 我是否关注了他
        private Boolean isSelf;      // 是否是查看自己的主页
    }
}

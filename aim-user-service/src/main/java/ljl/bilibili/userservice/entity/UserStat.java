package ljl.bilibili.userservice.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_stats_user")
public class UserStat {
    @TableId(type = IdType.INPUT) // ID 手动输入，与 user_id 一致
    private Long userId;

    private Integer videoCount;
    private Long totalPlayCount;
    private Long totalLikeCount;
    private Long totalFavCount;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    // 初始化方法
    public static UserStat init(Long userId) {
        UserStat stat = new UserStat();
        stat.setUserId(userId);
        stat.setVideoCount(0);
        stat.setTotalPlayCount(0L);
        stat.setTotalLikeCount(0L);
        stat.setTotalFavCount(0L);
        return stat;
    }
}

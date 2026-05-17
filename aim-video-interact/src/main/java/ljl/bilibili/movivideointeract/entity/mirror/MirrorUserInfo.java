package ljl.bilibili.movivideointeract.entity.mirror;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

@TableName("t_mirror_user_info")
@Data
public class MirrorUserInfo implements Serializable {

    /**
     * 源用户ID
     */
    @TableId(type = IdType.INPUT)
    private Long userId;
    /**
     * 昵称
     */
    private String nickName;
    /**
     * 头像
     */
    private String avatar;
    /**
     * 用户简介
     */
    private String intro;
    /**
     * 本地同步更新时间
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}

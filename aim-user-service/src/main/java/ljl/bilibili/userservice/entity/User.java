package ljl.bilibili.userservice.entity;

import com.baomidou.mybatisplus.annotation.*;
import ljl.bilibili.enums.roles.AuthRole;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@TableName("t_user_auth")
@Accessors(chain = true)
public class User implements Serializable {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;

    @TableField("uid")
    private String uid;

    @TableField("password")
    private String password;

    @TableField("role")
    private AuthRole role;

    @TableField("phone_number")
    private String phoneNumber;

    @TableField("mail_number")
    private String mailNumber;

    @TableField("ban_reason")
    private String banReason;

    @TableField("ban_expire_time")
    private LocalDateTime banExpireTime;

    @TableField(value = "create_time",fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time",fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
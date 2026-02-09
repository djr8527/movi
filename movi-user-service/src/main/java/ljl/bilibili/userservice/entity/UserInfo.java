package ljl.bilibili.userservice.entity;

import com.baomidou.mybatisplus.annotation.*;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
* 用户基本信息表
*/
@Data
@TableName("t_user_info")
public class UserInfo implements Serializable {

    /**
    * 用户ID (关联t_user_auth.id)
    */
    @ApiModelProperty("用户ID (关联t_user_auth.id)")
    @TableId(value = "user_id",type = IdType.INPUT)
    private Long userId;
    /**
    * 昵称
    */
    @ApiModelProperty("昵称")
    @TableField("nick_name")
    private String nickName;
    /**
    * 头像在minio中的object key
    */
    @ApiModelProperty("头像在minio中的object key")
    @TableField("avatar")
    private String avatar;
    /**
    * 背景在minio中的object key
    */
    @ApiModelProperty("背景在minio中的object key")
    @TableField("background")
    private String background;
    /**
    * 个人简介
    */
    @ApiModelProperty("个人简介")
    @TableField("intro")
    private String intro;
    /**
    * 性别: 0未知, 1男, 2女
    */
    @ApiModelProperty("性别: 0未知, 1男, 2女")
    @TableField("gender")
    private Integer gender;
    /**
    * 生日
    */
    @ApiModelProperty("生日")
    @TableField("birth")
    private LocalDate birth;
    /**
    * 创建时间
    */
    @ApiModelProperty("创建时间")
    @TableField(value = "create_time",fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    /**
    * 更新时间
    */
    @ApiModelProperty("更新时间")
    @TableField(value = "update_time",fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}

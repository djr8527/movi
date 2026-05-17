package ljl.bilibili.movivideointeract.model.dto;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class UserMqDTO {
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
    private LocalDateTime updateTime;

}

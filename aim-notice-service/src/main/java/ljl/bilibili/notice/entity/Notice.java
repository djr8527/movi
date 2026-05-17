package ljl.bilibili.notice.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 消息通知表
 */
@TableName("t_notice")
@Data
public class Notice implements Serializable {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /**
     * 1-点赞 2-回复 3-收藏 4-系统
     */
    private Integer type;
    /**
     * 发送者ID列表，逗号分隔（合并后）
     */
    private String senderIds;
    /**
     * 发送者数量
     */
    private Integer senderCount;
    /**
     *
     */
    private Long receiverId;
    /**
     * 目标ID
     */
    private Long targetId;
    /**
     * 1-视频 2-评论
     */
    private Integer targetType;
    /**
     * JSON扩展
     */
    private String extra;
    /**
     * 0-未读 1-已读
     */
    private Integer status;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}

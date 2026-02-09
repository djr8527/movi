package ljl.bilibili.movivideointeract.entity.comment;

import com.baomidou.mybatisplus.annotation.*;
import ljl.bilibili.movivideointeract.model.enums.CommentStatus;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_comment")
public class Comment {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    @TableField("video_id")
    private Long videoId;

    @TableField("top_id")
    private Long topId;

    @TableField("parent_id")
    private Long parentId;

    @TableField("user_id")
    private Long userId;

    @TableField("reply_to_user_id")
    private Long replyToUserId;

    // 评论状态 0-审核中 1-正常 -1用户删除 - 2风控违规
    @TableField("status")
    private CommentStatus Status;

    @TableField("is_top")
    private Integer isTop;

    @TableField(value = "create_time",fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}

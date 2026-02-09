package ljl.bilibili.movivideointeract.entity.like;

import com.baomidou.mybatisplus.annotation.*;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_likes")
public class Like {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    @TableField("user_id")
    private Long userId;
    @TableField("target_id")
    private Long targetId;
    @TableField("target_type")
    private BizContentType targetType;
    @TableField("author_id")
    private Long authorId;
    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}

package ljl.bilibili.userservice.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_follow")
public class Follow {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("fans_id")
    private Long fansId;
    @TableField("idol_id")
    private Long idolId;
    @TableField(value = "create_time",fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}

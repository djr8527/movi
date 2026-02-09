package ljl.bilibili.movivideointeract.entity.mapping;

import com.baomidou.mybatisplus.annotation.*;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_interaction_author_mapping")
public class ContentAuthorMapping {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 分片键 (Sharding Key)
     * 注意：这张表必须用 targetId 分片，而不是 userId
     */
    @TableField("target_id")
    private Long targetId;

    /**
     * 类型 (1-视频, 2-评论)
     */
    @TableField("target_type")
    private BizContentType targetType;

    /**
     * 我们最想要的数据
     */
    @TableField("author_id")
    private Long authorId;

    // 可选冗余
    @TableField("category_id")
    private Integer categoryId;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}

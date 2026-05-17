package ljl.bilibili.movivideointeract.entity.stats;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.experimental.Accessors;

@Data
@TableName("t_stats_video")
@Accessors(chain = true)
public class VideoStats {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    @TableField("video_id")
    private Long videoId;

    @TableField("author_id")
    private Long authorId;

    @TableField(value = "like_count",fill = FieldFill.INSERT)
    private Long likeCount;

    @TableField(value = "collect_count",fill = FieldFill.INSERT)
    private Long collectCount;

    @TableField(value = "play_count",fill = FieldFill.INSERT)
    private Long playCount;

    @TableField(value = "danmaku_count",fill = FieldFill.INSERT)
    private Long danmakuCount;

    @TableField(value="comment_count",fill = FieldFill.INSERT)
    private Long commentCount;
}
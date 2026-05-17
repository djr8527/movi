package ljl.bilibili.video.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@TableName("t_mirror_video_stats")
public class MirrorVideoStatsEntity implements Serializable {
    @TableId(type = IdType.INPUT)
    private Long videoId;
    private Long playCount;
    private Long likeCount;
    private Long commentCount;
    private Long collectCount;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}

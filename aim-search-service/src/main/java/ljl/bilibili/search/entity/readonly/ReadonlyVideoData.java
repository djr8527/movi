package ljl.bilibili.search.entity.readonly;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("t_stats_video")
public class ReadonlyVideoData {
    @TableId
    private Long id;
    private Long videoId;
    private Long authorId;
    private Long likeCount;
    private Long collectCount;
    private Long playCount;
    private Long danmakuCount;
    private Long commentCount;
}

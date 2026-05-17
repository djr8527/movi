package ljl.bilibili.search.entity.readonly;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_video_info")
public class ReadonlyVideoInfo {
    @TableId
    private Long id;
    private Long userId;
    private String title;
    private String category;
    private String intro;
    private String videoUrl;
    private String coverUrl;
    private String duration;
    private Integer status;
    private LocalDateTime createTime;
}

package ljl.bilibili.movivideointeract.entity.play;

import java.io.Serializable;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

/**
 * 用户视频观看历史表
 */
@TableName("t_video_history")
@Data
public class VideoHistory implements Serializable {

    /**
     * 主键ID (雪花算法)
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /**
     * 用户ID
     */

    private Long userId;
    /**
     * 视频ID
     */

    private Long videoId;
    /**
     * 视频标题（冗余快照）
     */

    private String videoTitle;
    /**
     * 视频封面URL（冗余快照）
     */

    private String videoCover;
    /**
     * 作者名（冗余快照）
     */
    private String authorName;
    /**
     * 视频时长（冗余快照）
     */
    private Integer length;
    /**
     * 观看进度（秒）
     */
    private Integer progress;

    /**
     * 最后播放时间
     */
    private Long viewTime;

    /**
     * 视频状态：0=失效，1=有效
     */
    private Integer status;
    /**
     * 软删除：0=否，>0=删除时间戳
     */
    private Long isDeleted;
    /**
     * 首次观看时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    /**
     * 最近观看时间
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}

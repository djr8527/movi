package ljl.bilibili.movivideointeract.entity.mirror;

import java.io.Serializable;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@TableName("t_mirror_video_info")
@Data
public class MirrorVideoInfo implements Serializable {

    /**
    * 源视频ID
    */
    @TableId(type = IdType.INPUT)
    private Long videoId;
    /**
    * 作者id
    */
    private Long userId;
    /**
    * 视频名称
    */
    private String title;
    /**
    * 视频简介
    */
    private String intro;
    /**
     * 视频类别
     */
    private Integer category;
    /**
    * 视频播放地址
    */
    private String videoUrl;
    /**
    * 视频封面地址
    */
    private String coverUrl;
    /**
     * 视频状态
     */
    private Integer status;
    /**
    * 视频长度(秒)
    */
    private Integer duration;
    /**
    * 原视频创建时间
    */
    private LocalDateTime createTime;
    /**
    * 本地同步更新时间
    */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}

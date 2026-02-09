package ljl.bilibili.video.entity;

import com.baomidou.mybatisplus.annotation.*;
import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.video.model.enums.VideoCategoryEnum;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;


@Data
@TableName("t_video_info")
public class VideoInfoEntity implements Serializable {

    /**
    * 主键ID
    */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long userId;
    private String fileMd5;
    private String name;
    private VideoCategoryEnum category;
    private String intro;
    private String objectKeyHls;
    private String objectKeyCover;
    private Integer length;
    private TranscodeStatus status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}

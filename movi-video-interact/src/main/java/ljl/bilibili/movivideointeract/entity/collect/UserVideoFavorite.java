package ljl.bilibili.movivideointeract.entity.collect;

import com.baomidou.mybatisplus.annotation.*;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.NotNull;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
* 用户视频收藏去重表
* @TableName t_user_video_favorite
*/
@TableName("t_user_video_favorite")
@Data
public class UserVideoFavorite implements Serializable {

    /**
    * 主键ID (雪花算法)
    */
    @ApiModelProperty("主键ID (雪花算法)")
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /**
    * 用户ID
    */
    @ApiModelProperty("用户ID")
    private Long userId;
    /**
    * 视频ID
    */
    @ApiModelProperty("视频ID")
    private Long videoId;
    /**
    * 状态：1=已收藏，2=已取消
    */
    @ApiModelProperty("状态：1=已收藏，2=已取消")
    private Integer status;
    /**
    * 软删除：0=否，1=是
    */
    @ApiModelProperty("软删除：0=否，1=是")
    @TableLogic(value = "0",delval = "1")
    private Integer isDeleted;
    /**
    * 首次收藏时间
    */
    @ApiModelProperty("首次收藏时间")
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    /**
    * 最近更新时间
    */
    @ApiModelProperty("最近更新时间")
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}

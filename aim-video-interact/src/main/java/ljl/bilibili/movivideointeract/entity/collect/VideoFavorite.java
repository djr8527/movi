package ljl.bilibili.movivideointeract.entity.collect;

import com.baomidou.mybatisplus.annotation.*;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
* 收藏夹内视频明细表
* @TableName t_video_favorite
*/
@TableName("t_video_favorite")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VideoFavorite implements Serializable {

    /**
    * 主键ID (雪花算法)
    */
    @ApiModelProperty("主键ID (雪花算法)")
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /**
    * 用户ID (冗余)
    */
    @ApiModelProperty("用户ID (冗余)")
    private Long userId;
    /**
    * 视频ID
    */
    @ApiModelProperty("视频ID")
    private Long videoId;
    /**
     * 视频标题
     */
    @ApiModelProperty("视频标题")
    private String videoTitle;
    /**
     * 视频封面
     */
    @ApiModelProperty("视频封面")
    private String videoCover;
    /**
     * 作者名
     */
    @ApiModelProperty("作者名")
    private String authorName;
    /**
     * 视频时长
     */
    @ApiModelProperty("视频时长")
    private Integer length;
    /**
    * 状态：1=有效，2=失效
    */
    @ApiModelProperty("状态：1=有效，2=失效")
    private Integer status;
    /**
     * 收藏夹ID
     */
    @ApiModelProperty("收藏夹ID")
    private Long folderId;
    /**
    * 软删除：0=否，1=是
    */
    @ApiModelProperty("软删除：0=否，>0 删除时间戳")
    private Long isDeleted;
    /**
    * 加入收藏夹时间
    */
    @ApiModelProperty("加入收藏夹时间")
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    /**
    * 更新时间
    */
    @ApiModelProperty("更新时间")
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

}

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
 * 用户收藏夹表
 *
 * @TableName t_favorite_folder
 */
@TableName("t_favorite_folder")
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class FavoriteFolder implements Serializable {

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
     * 收藏夹名称
     */
    @ApiModelProperty("收藏夹名称")
    private String name;
    /**
     * 是否默认收藏夹：1=是，0=否
     */
    @ApiModelProperty("是否默认收藏夹：1=是，0=否")
    private Integer isDefault;
    /**
     * 可见性：1=仅自己可见，2=可公开展示
     */
    @ApiModelProperty("可见性：0=仅自己可见，1=可公开展示")
    private Integer visibility;
    /**
     * 冗余：收藏夹内视频数量
     */
    @ApiModelProperty("冗余：收藏夹内视频数量")
    private Integer videoCount;
    /**
     * 软删除：0=否，1=是
     */
    @ApiModelProperty("软删除：0=否，1=是")
    @TableLogic(value = "0",delval = "1")
    private Integer isDeleted;
    /**
     * 创建时间
     */
    @ApiModelProperty("创建时间")
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    /**
     * 更新时间
     */
    @ApiModelProperty("更新时间")
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

}

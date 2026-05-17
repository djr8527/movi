package ljl.bilibili.userservice.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.experimental.Accessors;

@Data
@TableName("t_privilege")
@Accessors(chain = true)
public class Privilege {
    @TableId(type = IdType.ASSIGN_ID)
    Long id;
    @TableField("user_id")
    Long userId;
    @TableField("collect_group")
    Integer collectGroup;
    @TableField("remotely_like")
    Integer remotelyLike;
    @TableField("fans_list")
    Integer fansList;
    @TableField("idol_list")
    Integer idolList;
    @TableField("video_submission")
    Integer videoSubmission;
}

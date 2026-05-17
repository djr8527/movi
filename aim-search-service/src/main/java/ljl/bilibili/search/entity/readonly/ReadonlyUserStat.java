package ljl.bilibili.search.entity.readonly;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("t_stats_user")
public class ReadonlyUserStat {
    @TableId(type = IdType.INPUT)
    private Long userId;
    private Integer videoCount;
    private Long totalPlayCount;
    private Long totalLikeCount;
    private Long totalFavCount;
}

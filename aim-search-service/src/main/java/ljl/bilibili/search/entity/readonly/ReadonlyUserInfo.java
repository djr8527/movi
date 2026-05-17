package ljl.bilibili.search.entity.readonly;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("t_user_info")
public class ReadonlyUserInfo {
    @TableId
    private Long userId;
    private String nickName;
    private String avatar;
    private String intro;
}

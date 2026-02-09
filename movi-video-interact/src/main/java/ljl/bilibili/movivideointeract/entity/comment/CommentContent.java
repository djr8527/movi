package ljl.bilibili.movivideointeract.entity.comment;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("t_comment_content")
public class CommentContent {
    @TableId(type = IdType.INPUT) // 由评论主表生成ID后手动输入
    private Long id;
    @TableField("content")
    private String content;
}

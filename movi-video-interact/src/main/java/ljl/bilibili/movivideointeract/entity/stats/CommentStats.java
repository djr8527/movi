package ljl.bilibili.movivideointeract.entity.stats;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;


@Data
@TableName("t_stats_comment")
public class CommentStats {
    @TableId(type = IdType.INPUT) // 由评论主表生成ID后手动输入
    private Long id;
    @TableField("video_id")
    private Long videoId;
    @TableField("top_id")
    private Long topId;
    @TableField("author_id")
    private Long AuthorId;
    @TableField("like_count")
    private Long likeCount;
    @TableField("comment_count")
    private Long commentCount;
    @TableField(value = "create_time",fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 静态初始化方法，用于评论发布时
     */
    public static CommentStats init(Long commentId, Long authorId, Long videoId, Long topId) {
        CommentStats data = new CommentStats();
        data.setVideoId(videoId);
        data.setTopId(topId);
        data.setId(commentId);
        data.setAuthorId(authorId);
        data.setLikeCount(0L);
        data.setCommentCount(0L);
        data.setCreateTime(LocalDateTime.now());
        return data;
    }
}

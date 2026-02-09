package ljl.bilibili.movivideointeract.model.message;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import ljl.bilibili.movivideointeract.entity.comment.Comment;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.beans.BeanUtils;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class CommentMessage {
    private Long commentId;//主键id
    private Long videoId;//视频id
    private Long topId;//顶评论id
    private Long parentId;//父评论id
    private Long userId;//发评论的人的id
    private Long replyToUserId;//回复用户id 或者视频up主
    private String content;
    // todo 状态保留，只做基础功能

    @JsonSerialize(using = LocalDateTimeSerializer.class)
    @JsonDeserialize(using = LocalDateTimeDeserializer.class)
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime createTime;//评论时间

    public static Comment toCommentEntity(CommentMessage message){
        Comment comment = new Comment();
        BeanUtils.copyProperties(message,comment);
        return comment;
    }
}

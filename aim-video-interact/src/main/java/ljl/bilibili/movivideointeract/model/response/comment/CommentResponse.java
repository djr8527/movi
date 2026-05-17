package ljl.bilibili.movivideointeract.model.response.comment;

import ljl.bilibili.movivideointeract.model.dto.CommentInfo;
import ljl.bilibili.movivideointeract.model.dto.UserInfoDetail;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CommentResponse {
    // 基础信息
    private Long id;
    private String content;
    private Long createTime;

    // 用户信息 (User Service)
    private UserInfoDetail userInfo; // 头像、昵称、等级

    // 回复上下文 (如果是楼中楼，回复了谁)
    private UserInfoDetail replyToUserInfo;

    // 统计数据 (Count Service)
    private CommentInfo commentInfo;

    // 楼中楼预览 (仅在根评论列表中出现)
    // 对应我们之前设计的 "Top 2 子评论挂载"
    private List<CommentResponse> topReplies;
    private Long replyCommentCount;//子评论回复数量
}

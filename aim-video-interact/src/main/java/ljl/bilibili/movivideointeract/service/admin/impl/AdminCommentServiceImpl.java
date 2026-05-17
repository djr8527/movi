package ljl.bilibili.movivideointeract.service.admin.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import ljl.bilibili.movivideointeract.entity.comment.Comment;
import ljl.bilibili.movivideointeract.entity.comment.CommentContent;
import ljl.bilibili.movivideointeract.facade.CacheFacade;
import ljl.bilibili.movivideointeract.mapper.comment.CommentContentMapper;
import ljl.bilibili.movivideointeract.mapper.comment.CommentMapper;
import ljl.bilibili.movivideointeract.model.dto.UserInfoDetail;
import ljl.bilibili.movivideointeract.model.enums.CommentStatus;
import ljl.bilibili.movivideointeract.model.request.admin.CommentAuditRequest;
import ljl.bilibili.movivideointeract.model.response.admin.AdminCommentVO;
import ljl.bilibili.movivideointeract.service.admin.AdminCommentService;
import ljl.bilibili.util.PageResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
public class AdminCommentServiceImpl implements AdminCommentService {
    @Resource
    private CommentMapper commentMapper;
    @Resource
    private CommentContentMapper commentContentMapper;
    @Resource
    private CacheFacade cacheFacade;

    @Override
    public PageResult<AdminCommentVO> listComments(Integer status, Long videoId, Integer page, Integer size) {
        LambdaQueryWrapper<Comment> wrapper = new LambdaQueryWrapper<>();
        if (status != null) {
            wrapper.eq(Comment::getStatus, status);
        }
        if (videoId != null) {
            wrapper.eq(Comment::getVideoId, videoId);
        }
        wrapper.orderByDesc(Comment::getCreateTime);

        Page<Comment> commentPage = commentMapper.selectPage(new Page<>(page, size), wrapper);
        List<Comment> records = commentPage.getRecords();
        if (records.isEmpty()) {
            return PageResult.of(Collections.emptyList(), 0L);
        }

        // 批量查询评论内容
        List<Long> ids = records.stream().map(Comment::getId).collect(Collectors.toList());
        List<CommentContent> contentList = commentContentMapper.getCommentContentByIds(ids);
        Map<Long, String> contentMap = contentList.stream()
                .collect(Collectors.toMap(CommentContent::getId, CommentContent::getContent));

        // 批量查询用户信息（uid、昵称、头像）
        List<Long> userIds = records.stream().map(Comment::getUserId).distinct().collect(Collectors.toList());
        Map<Long, UserInfoDetail> userInfoMap = cacheFacade.getUserInfoBatch(userIds);

        List<AdminCommentVO> voList = records.stream().map(comment -> {
            AdminCommentVO vo = new AdminCommentVO();
            vo.setId(comment.getId());
            vo.setVideoId(comment.getVideoId());
            UserInfoDetail userInfo = userInfoMap.get(comment.getUserId());
            if (userInfo != null) {
                vo.setUid(userInfo.getUid());
                vo.setNickName(userInfo.getNickName());
                vo.setAvatar(userInfo.getAvatar());
            }
            vo.setContent(contentMap.get(comment.getId()));
            vo.setStatus(comment.getStatus().getCode());
            vo.setTopId(comment.getTopId());
            vo.setParentId(comment.getParentId());
            vo.setCreateTime(comment.getCreateTime());
            return vo;
        }).collect(Collectors.toList());

        return PageResult.of(voList, commentPage.getTotal());
    }

    @Override
    public void auditComment(CommentAuditRequest request) {
        CommentStatus targetStatus = Boolean.TRUE.equals(request.getApproved())
                ? CommentStatus.NORMAL : CommentStatus.ILLEGAL;
        LambdaUpdateWrapper<Comment> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Comment::getId, request.getCommentId())
                .set(Comment::getStatus, targetStatus);
        commentMapper.update(null, wrapper);
    }

    @Override
    public void deleteComment(Long commentId) {
        LambdaUpdateWrapper<Comment> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Comment::getId, commentId)
                .set(Comment::getStatus, CommentStatus.ADMIN_DELETE);
        commentMapper.update(null, wrapper);
    }
}

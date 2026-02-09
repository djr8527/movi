package ljl.bilibili.movivideointeract.mapper.comment;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.movivideointeract.entity.comment.Comment;
import ljl.bilibili.movivideointeract.entity.comment.CommentContent;
import ljl.bilibili.movivideointeract.entity.stats.CommentStats;
import ljl.bilibili.movivideointeract.model.enums.CommentStatus;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface CommentMapper extends BaseMapper<Comment> {

    @Select("select " +
            "case when top_id!=0 then top_id else id)" +
            "from t_comment where id = #{parentId}")
    Long getTopIdByParentId(@Param("parentId") Long parentId);

    @Select("select " +
            "top_id " +
            "from t_comment where id = #{commentId}")
    Long getTopIdById(@Param("commentId") Long commentId);

    @Select("<script> " +
            "select * " +
            "from t_comment " +
            "where id in " +
            "<foreach collection='ids' item='id' separator=',' open='(' close=')'>" +
            "#{id} " +
            "</foreach>" +
            "</script>")
    List<CommentContent> getCommentByIds(@Param("ids") List<Long> ids);

    @Select("select " +
            "parent_id " +
            "from t_comment where id = #{commentId}")
    Long getParentIdById(@Param("commentId") Long commentId);

    // 找出根评论的所有回复id以及自身
    @Select("select id" +
            "from t_comment " +
            "where id=#{commentId} or top_id=#{commentId}")
    List<Long> getTopAndReplyCommentId(@Param("commentId") Long commentId);

    @Select("select count(id)" +
            "from t_comment " +
            "where id=#{commentId} or top_id=#{commentId}")
    int getTopAndReplyCount(@Param("commentId") Long commentId);

    // 找出楼中楼评论的所有回复id以及自身
    @Select("select id " +
            "from t_comment " +
            "where id=#{commentId} or parent_id=#{commentId}")
    List<Long> getSubAndReplyCommentId(@Param("commentId") Long commentId);

    // 找出楼中楼评论的所有回复id以及自身
    @Select("select count(id) " +
            "from t_comment " +
            "where id=#{commentId} or parent_id=#{commentId}")
    int getSubAndReplyCount(@Param("commentId") Long commentId);

    // 逻辑删除根评论的所有回复id以及自身
    @Update("update t_comment " +
            "set status=#{status} " +
            "where (id=#{commentId} or top_id=#{commentId}) " +
            "and status=1")
    int deleteTopCommentReplyLogic(@Param("commentId") Long commentId,@Param("status") CommentStatus status);

    // 逻辑删除楼中楼评论的自身，不删除其他，避免孤儿评论（A->B->C->D,A是根，删除B不影响C、D）
    @Update("update t_comment " +
            "set status=#{status} " +
            "where id=#{commentId} and status=1")
    int deleteSubCommentReplyLogic(@Param("commentId") Long commentId,@Param("status") CommentStatus status);
}

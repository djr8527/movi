package ljl.bilibili.movivideointeract.mapper.comment;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.movivideointeract.entity.comment.CommentContent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface CommentContentMapper extends BaseMapper<CommentContent> {

    @Select("<script> " +
            "select id,content " +
            "from t_comment_content " +
            "where id in " +
            "<foreach collection='ids' item='id' separator=',' open='(' close=')'>" +
            "#{id} " +
            "</foreach>" +
            "</script>")
    List<CommentContent> getCommentContentByIds(@Param("ids") List<Long> ids);
}

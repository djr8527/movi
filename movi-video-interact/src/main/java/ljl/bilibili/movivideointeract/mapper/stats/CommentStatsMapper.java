package ljl.bilibili.movivideointeract.mapper.stats;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.movivideointeract.entity.comment.Comment;
import ljl.bilibili.movivideointeract.entity.stats.CommentStats;
import ljl.bilibili.movivideointeract.model.dto.LiteHotCacheInfo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface CommentStatsMapper extends BaseMapper<CommentStats> {

    @Select("select s.id, s.like_count,s.comment_count,s.create_time " +
            "from t_stats_comment s " +
            "inner join t_comment c on s.id = c.id " +
            "where s.video_id=#{videoId} and s.top_id=0 and c.status=1 " +
            "order by s.like_count desc " +
            "limit 200")
    List<LiteHotCacheInfo> getTopHotLite(@Param("videoId") Long videoId);

    @Select("select s.id, s.like_count,s.comment_count,s.create_time  " +
            "from t_stats_comment s " +
            "inner join t_comment c on s.id = c.id " +
            "where s.top_id=#{topId} and c.status=1 " +
            "order by s.like_count desc " +
            "limit 200")
    List<LiteHotCacheInfo> getSubHotLite(@Param("topId") Long topId);

    @Select("select s.* " +
            "from t_stats_comment s " +
            "inner join t_comment c on s.id = c.id " +
            "where s.video_id=#{videoId} and s.top_id=0 and c.status=1 " +
            "order by s.like_count desc " +
            "limit 500")
    List<CommentStats> getTopHotByLikeCount(@Param("videoId") Long videoId);

    @Select("select s.* " +
            "from t_stats_comment s " +
            "inner join t_comment c on s.id = c.id " +
            "where s.top_id=#{topId} and c.status=1 " +
            "order by s.like_count desc " +
            "limit 500")
    List<CommentStats> getSubHotByLikeCount(@Param("topId") Long topId);

    @Select("select s.* " +
            "from t_stats_comment s " +
            "inner join t_comment c on s.id = c.id " +
            "where s.video_id=#{videoId} and s.top_id=0 and c.status=1 " +
            "order by s.comment_count desc " +
            "limit 500")
    List<CommentStats> getTopHotByReplyCount(@Param("videoId") Long videoId);

    @Select("select s.* " +
            "from t_stats_comment s " +
            "inner join t_comment c on s.id = c.id " +
            "where s.top_id=#{topId} and c.status=1 " +
            "order by s.comment_count desc " +
            "limit 500")
    List<CommentStats> getSubHotByReplyCount(@Param("topId") Long topId);

    @Select("select s.* " +
            "from t_stats_comment s " +
            "inner join t_comment c on s.id = c.id " +
            "where s.video_id=#{videoId} and s.top_id=0 and c.status=1 " +
            "order by s.create_time desc " +
            "limit 500")
    List<CommentStats> getTopHotByTime(@Param("videoId") Long videoId);

    @Select("select s.* " +
            "from t_stats_comment s " +
            "inner join t_comment c on s.id = c.id " +
            "where s.top_id=#{topId} and c.status=1 " +
            "order by s.create_time desc " +
            "limit 500")
    List<CommentStats> getSubHotByTime(@Param("topId") Long topId);
}

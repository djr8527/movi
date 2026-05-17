package ljl.bilibili.movivideointeract.mapper.like;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.movivideointeract.entity.like.Like;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface LikeMapper extends BaseMapper<Like> {
    @Select("<script> " +
            "SELECT " +
            "    t.biz_id as bizId, " +
            "    a.id IS NOT NULL as likeStatus " +
            "FROM ( " +
            "    <foreach collection='bizIds' item='bizId' separator=',' open='SELECT ' close=' UNION ALL' > " +
            "        #{bizId} AS biz_id " +
            "    </foreach> " +
            ") t " +
            "LEFT JOIN t_like a ON t.biz_id = a.target_id " +
            "    AND a.user_id = #{userId} " +
            "    AND a.target_type = #{bizType} " +
            "</script>")
    Map<Long, Boolean> getLikeStatusBatch(
            @Param("bizIds") List<Long> bizIds,
            @Param("userId") Long userId,
            @Param("bizType") BizContentType bizType);
}

package ljl.bilibili.search.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 只读 Mapper：查询 t_follow 表的关注关系
 */
@Mapper
public interface FollowReadMapper {

    /**
     * 批量查询 fansId 关注的 idolId 列表（仅返回已关注的）
     */
    @Select({
            "<script>",
            "SELECT idol_id FROM t_follow",
            "WHERE fans_id = #{fansId}",
            "AND idol_id IN",
            "<foreach item='id' collection='idolIds' open='(' separator=',' close=')'>",
            "#{id}",
            "</foreach>",
            "</script>"
    })
    List<Long> findFollowedIdolIds(@Param("fansId") Long fansId,
                                   @Param("idolIds") List<Long> idolIds);
}

package ljl.bilibili.userservice.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.userservice.entity.Follow;
import ljl.bilibili.userservice.model.dto.IdCount;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface FollowMapper extends BaseMapper<Follow> {
    @Select({
            "<script>",
            "SELECT idol_id AS id, COUNT(*) AS count",
            "FROM t_follow",
            "WHERE idol_id IN",
            "<foreach item='id' collection='ids' open='(' separator=',' close=')'>",
            "#{id}",
            "</foreach>",
            "GROUP BY idol_id",
            "</script>"
    })
    List<IdCount> getFansCount(List<Long> ids);

    @Select({
            "<script>",
            "SELECT fans_id AS id, COUNT(*) AS count",
            "FROM t_follow",
            "WHERE fans_id IN",
            "<foreach item='id' collection='ids' open='(' separator=',' close=')'>",
            "#{id}",
            "</foreach>",
            "GROUP BY fans_id",
            "</script>"
    })
    List<IdCount> getIdolCount(List<Long> ids);

}

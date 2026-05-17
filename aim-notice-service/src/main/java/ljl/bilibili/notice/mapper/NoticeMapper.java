package ljl.bilibili.notice.mapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.notice.entity.Notice;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface NoticeMapper extends BaseMapper<Notice> {

    /**
     * 按类型统计未读数，用于 Redis 丢失时重建
     */
    @Select("SELECT type, COUNT(*) AS cnt FROM t_notice WHERE receiver_id = #{receiverId} AND status = 0 GROUP BY type")
    List<Map<String, Object>> countUnreadByType(@Param("receiverId") Long receiverId);
}

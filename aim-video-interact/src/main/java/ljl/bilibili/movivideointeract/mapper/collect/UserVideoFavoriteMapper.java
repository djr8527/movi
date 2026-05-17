package ljl.bilibili.movivideointeract.mapper.collect;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.movivideointeract.entity.collect.UserVideoFavorite;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface UserVideoFavoriteMapper extends BaseMapper<UserVideoFavorite> {

    @Insert("INSERT INTO t_user_video_favorite (id,user_id, video_id, create_time, update_time, is_deleted) " +
            "VALUES (#{id},#{userId}, #{videoId}, #{createTime}, #{updateTime}, 0) " +
            "ON DUPLICATE KEY UPDATE " +
            "is_deleted = 0, " +
            "update_time = #{updateTime}, " +
            "create_time = #{createTime}")
        // 可选：如果你希望再次收藏时排在最前面，需要更新 create_time
    int insertDuplicateUpdate(
            @Param("id") Long id,
            @Param("userId") Long userId,
            @Param("videoId") Long videoId,
            @Param("createTime") LocalDateTime createTime,
            @Param("updateTime") LocalDateTime updateTime);

    @Update("<script>" +
            "UPDATE t_user_video_favorite SET is_deleted = 1, update_time = NOW() " +
            "WHERE user_id = #{userId} " +
            "AND video_id IN " +
            "<foreach collection='videoIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>" +
            "</script>")
    void updateBatchDeleted(@Param("userId") Long userId, @Param("videoIds") List<Long> videoIds);
}

package ljl.bilibili.movivideointeract.mapper.play;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.movivideointeract.entity.play.VideoHistory;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface PlayMapper extends BaseMapper<VideoHistory> {

    /**
     * 1. 批量新增/更新 (Batch Upsert)
     * 使用 <script> 标签包裹，配合 <foreach> 实现批量
     * 注意：VALUES() 函数在 MySQL 8.0.20+ 建议改为 NEW.col_name，但 VALUES(col) 依然兼容
     */
    @Insert("<script>" +
            "INSERT INTO t_video_history " +
            "(id, user_id, video_id, progress, view_time, video_title, video_cover, author_name,length,status, create_time, update_time, is_deleted) " +
            "VALUES " +
            "<foreach collection='list' item='item' separator=','> " +
            "(#{item.id}, #{item.userId}, #{item.videoId}, #{item.progress}, #{item.viewTime}, " +
            "#{item.videoTitle}, #{item.videoCover}, #{item.authorName}, #{item.length}, #{item.status}, NOW(), NOW(), 0) " +
            "</foreach> " +
            "ON DUPLICATE KEY UPDATE " +
            "view_time = IF(VALUES(view_time) > view_time, VALUES(view_time), view_time), " +
            "progress = IF(VALUES(view_time) > view_time, VALUES(progress), progress), " +
            "is_deleted = 0, " +
            "update_time = NOW()" +
            "</script>")
    void batchSaveOrUpdateHistory(@Param("list") List<VideoHistory> list);

    /**
     * 2. 批量删除 (指定多个视频ID)
     * 使用 <script> 和 <foreach> 生成 IN (...) 语句
     */
    @Update("<script>" +
            "UPDATE t_video_history " +
            "SET is_deleted = 1, update_time = NOW() " +
            "WHERE user_id = #{userId} " +
            "AND video_id IN " +
            "<foreach collection='videoIds' item='vid' open='(' separator=',' close=')'> " +
            "#{vid} " +
            "</foreach>" +
            "</script>")
    void deleteBatchIds(@Param("userId") Long userId, @Param("videoIds") List<Long> videoIds);

    /**
     * 3. 清空该用户所有历史
     * 简单的 SQL，不需要 <script>，直接写
     */
    @Update("UPDATE t_video_history SET is_deleted = 1, update_time = NOW() WHERE user_id = #{userId} AND is_deleted = 0")
    void clearUserHistory(@Param("userId") Long userId);
}

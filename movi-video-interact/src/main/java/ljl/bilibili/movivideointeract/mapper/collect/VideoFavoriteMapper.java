package ljl.bilibili.movivideointeract.mapper.collect;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.movivideointeract.entity.collect.VideoFavorite;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Set;

@Mapper
public interface VideoFavoriteMapper extends BaseMapper<VideoFavorite> {

    /**
     * 批量查询指定文件夹下的视频收藏记录
     * (包含已逻辑删除的记录，用于判断是 Insert 还是 Update/复活)
     *
     * @param userId    用户ID
     * @param videoId   视频ID
     * @param folderIds 涉及的收藏夹ID集合
     * @return 存在的记录列表 (Map映射用)
     */
    @Select("<script>" +
            "SELECT * FROM t_video_favorite " +
            "WHERE user_id = #{userId} " +
            "AND video_id = #{videoId} " +
            "AND folder_id IN " +
            "<foreach collection='folderIds' item='id' separator=',' open='(' close=')'>" +
            "#{id}" +
            "</foreach>" +
            "</script>")
    List<VideoFavorite> selectBatchIgnoreLogicDelete(@Param("userId") Long userId,
                                                     @Param("videoId") Long videoId,
                                                     @Param("folderIds") Set<Long> folderIds);

    // 查出userId的所有收藏了videoId的收藏夹folderIds
    @Select("select folder_id " +
            "from t_video_favorite " +
            "where user_id = #{userId} and " +
            "video_id=#{videoId} and " +
            "is_deleted=0")
    List<Long> selectFolderIdsByVideoId(@Param("userId") Long userId,
                                        @Param("videoId") Long videoId);

    @Update("<script>" +
            "update t_video_favorite " +
            "set is_deleted = 1 " +
            "where user_id = #{userId} and video_id=#{videoId} and folder_id in " +
            "<foreach collection='folderIds' item='folderId' separator=',' open='(' close=')'> " +
            "#{folderId}" +
            "</foreach>" +
            "</script>")
    int deleteVideoFavoritesBatch(@Param("userId") Long userId,
                                  @Param("folderIds") Set<Long> folderIds,
                                  @Param("videoId") Long videoId);

    // 1. [查] 找出指定收藏夹下的所有视频 ID
    @Select("SELECT video_id FROM t_video_favorite WHERE folder_id = #{folderId} AND user_id = #{userId} AND is_deleted = 0")
    List<Long> selectVideoIdsByFolderId(@Param("userId") Long userId, @Param("folderId") Long folderId);

    // 2. [查] 检查这批视频 ID 是否还在其他文件夹中存在 (返回还在的 ID)
    // 注意：因为我们在 Service 里是先执行删除当前文件夹记录，再调这个方法，所以这里查出来的就是"其他文件夹"的记录
    @Select("<script>" +
            "SELECT DISTINCT video_id FROM t_video_favorite " +
            "WHERE user_id = #{userId} " +
            "AND is_deleted = 0 " +
            "AND video_id IN " +
            "<foreach collection='videoIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>" +
            "</script>")
    List<Long> selectExistingVideoIds(@Param("userId") Long userId, @Param("videoIds") List<Long> videoIds);
}

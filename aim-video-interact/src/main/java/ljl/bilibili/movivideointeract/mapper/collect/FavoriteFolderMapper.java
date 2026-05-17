package ljl.bilibili.movivideointeract.mapper.collect;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.movivideointeract.entity.collect.FavoriteFolder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.Set;

@Mapper
public interface FavoriteFolderMapper extends BaseMapper<FavoriteFolder> {

    @Update("update t_favorite_folder " +
            "set name=#{name} " +
            "where user_id = #{userId} and " +
            "id=#{folderId} and " +
            "is_default!=1 and " +
            "is_deleted!=1 ")
    int updateFolderName(@Param("name") String newName,
                         @Param("userId") Long userId,
                         @Param("folderId") Long folderId);

    //删除时，批量更新toRemove的收藏夹计数
    @Update("<script>" +
            "update t_favorite_folder " +
            "set video_count=video_count-1 " +
            "where user_id = #{userId} and video_count>0 and " +
            "id in " +
            "<foreach collection='folderIds' item='id' separator=',' open='(' close=')'>" +
            "#{id}" +
            "</foreach>" +
            "</script>")
    int decreaseFolderVideoCountBatch(@Param("userId") Long userId,
                                      @Param("folderIds")Set<Long> folderIds);

    /**
     * 批量增加文件夹计数 (+1)
     * 用于收藏视频时
     */
    @Update("<script>" +
            "UPDATE t_favorite_folder " +
            "SET video_count = video_count + 1 " + // 这里的逻辑改为 +1
            "WHERE user_id = #{userId} " +
            "AND id IN " +
            "<foreach collection='folderIds' item='id' separator=',' open='(' close=')'>" +
            "#{id}" +
            "</foreach>" +
            "</script>")
    int increaseFolderVideoCountBatch(@Param("userId") Long userId,
                                      @Param("folderIds") Set<Long> folderIds);
}

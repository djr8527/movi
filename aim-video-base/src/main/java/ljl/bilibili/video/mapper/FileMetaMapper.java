package ljl.bilibili.video.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.service.IService;
import ljl.bilibili.video.entity.FileMetaEntity;
import org.apache.ibatis.annotations.*;

@Mapper
public interface FileMetaMapper extends BaseMapper<FileMetaEntity> {

    @Insert("insert ignore into t_file_meta " +
            "(file_md5,file_size,content_type,object_key_source,object_key_target," +
            "object_key_cover,transcoding_status,ref_count,is_uploaded,delete_flag) " +
            "values (#{fileMd5},#{fileSize},#{contentType},#{objectKeySource},#{objectKeyTarget}," +
            "#{objectKeyCover},#{transcodingStatus},#{refCount},#{isUploaded},#{deleteFlag})")
    int insertIgnore(FileMetaEntity entity);

    @Update("update t_file_meta " +
            "set ref_count = ref_count - 1, " +
            "delete_flag = case when (ref_count-1)>0 then 0 else 1 end " +
            "where file_md5=#{fileMd5} and ref_count>0 ")
    void updateRefCount(@Param("fileMd5") String fileMd5);
}

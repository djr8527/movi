package ljl.bilibili.movivideointeract.mapper.mirror;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.movivideointeract.entity.mirror.MirrorVideoInfo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface MirrorVideoInfoMapper extends BaseMapper<MirrorVideoInfo> {

    @Update("UPDATE t_mirror_video_info m " +
            "INNER JOIN t_video_info v ON m.video_id = v.id " +
            "SET m.create_time = v.create_time " +
            "WHERE m.create_time IS NULL AND v.create_time IS NOT NULL")
    int backfillCreateTime();
}

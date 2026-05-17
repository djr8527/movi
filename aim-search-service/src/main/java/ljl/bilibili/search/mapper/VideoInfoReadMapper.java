package ljl.bilibili.search.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.search.entity.readonly.ReadonlyVideoInfo;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface VideoInfoReadMapper extends BaseMapper<ReadonlyVideoInfo> {
}

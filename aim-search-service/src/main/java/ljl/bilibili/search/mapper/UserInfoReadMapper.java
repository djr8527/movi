package ljl.bilibili.search.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.search.entity.readonly.ReadonlyUserInfo;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserInfoReadMapper extends BaseMapper<ReadonlyUserInfo> {
}

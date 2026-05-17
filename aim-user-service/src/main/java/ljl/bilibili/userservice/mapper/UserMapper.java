package ljl.bilibili.userservice.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.userservice.entity.User;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserMapper extends BaseMapper<User> {

}

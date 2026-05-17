package ljl.bilibili.movicommonmq.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.movicommonmq.model.entity.MqErrorLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MqErrorLogMapper extends BaseMapper<MqErrorLog> {
}

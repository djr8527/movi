package ljl.bilibili.movicommonmq.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.movicommonmq.model.entity.MqProduceDeadLetter;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MqProduceDeadLetterMapper extends BaseMapper<MqProduceDeadLetter> {
}

package ljl.bilibili.transcode.mapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import ljl.bilibili.transcode.entity.TranscodeTask;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TranscodeTaskMapper extends BaseMapper<TranscodeTask> {
}

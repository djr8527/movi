package ljl.bilibili.movivideointeract.service.test;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import ljl.bilibili.movivideointeract.entity.stats.VideoStats;
import ljl.bilibili.movivideointeract.mapper.stats.VideoStatsMapper;
import org.springframework.stereotype.Service;

@Service
public class VideoServiceImpl extends ServiceImpl<VideoStatsMapper, VideoStats>
        implements VideoDataService {
}

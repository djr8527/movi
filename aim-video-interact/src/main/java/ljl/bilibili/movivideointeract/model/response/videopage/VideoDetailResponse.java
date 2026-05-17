package ljl.bilibili.movivideointeract.model.response.videopage;

import ljl.bilibili.movivideointeract.model.dto.StatsInfo;
import ljl.bilibili.movivideointeract.model.dto.UserInfoDetail;
import ljl.bilibili.movivideointeract.model.dto.VideoInfoDetail;
import ljl.bilibili.movivideointeract.model.response.play.VideoProgressResponse;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class VideoDetailResponse {
    // 视频基本信息
    private VideoInfoDetail videoInfoDetail;
    // 作者信息
    private UserInfoDetail userInfoDetail;
    // 统计数据
    StatsInfo statsInfo;
    // 用户交互状态
    private Boolean isLiked;
    private Boolean isCollected;
    private Boolean isFollow;
    // 播放进度
    private VideoProgressResponse progress;
}

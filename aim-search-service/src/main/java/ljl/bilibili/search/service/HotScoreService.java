package ljl.bilibili.search.service;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

@Component
public class HotScoreService {

    /**
     * 计算视频热度分
     * hotScore = (play×1 + like×3 + favorite×4 + comment×2 + danmaku×1) / (1 + 0.1 × daysSincePublish)
     */
    public float calculate(int playCount, int likeCount, int favoriteCount,
                           int commentCount, int danmakuCount, LocalDateTime publishTime) {
        long daysSincePublish = ChronoUnit.DAYS.between(publishTime.toLocalDate(), LocalDate.now());
        if (daysSincePublish < 0) {
            daysSincePublish = 0;
        }
        double weighted = playCount * 1.0
                + likeCount * 3.0
                + favoriteCount * 4.0
                + commentCount * 2.0
                + danmakuCount * 1.0;
        double decay = 1.0 + 0.1 * daysSincePublish;
        return (float) (weighted / decay);
    }
}

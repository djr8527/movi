package ljl.bilibili.search.service;

import ljl.bilibili.search.model.enums.RankingPeriod;
import ljl.bilibili.search.model.response.RankingVO;

import java.util.List;

public interface RankingService {

    /**
     * 获取排行榜
     *
     * @param period 排行榜周期（DAILY/WEEKLY/MONTHLY/YEARLY/ALL_TIME）
     * @param size   返回条数，默认 100
     * @return 排行榜列表（已按 score 降序，rank 从 1 开始）
     */
    List<RankingVO> getRanking(RankingPeriod period, Integer size);
}

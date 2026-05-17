package ljl.bilibili.search.handler;

import com.xxl.job.core.handler.annotation.XxlJob;
import ljl.bilibili.search.model.enums.RankingPeriod;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
@Slf4j
public class RankingCleanupHandler {

    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private RedissonClient redissonClient;

    /**
     * 排行榜过期 key 清理
     * 建议 cron: 0 0 3 * * ?（每天凌晨 3 点）
     */
    @XxlJob("rankingCleanup")
    public void rankingCleanup() {
        RLock lock = redissonClient.getLock("search:lock:rankingCleanup");
        boolean acquired = false;
        try {
            acquired = lock.tryLock(0, 300, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        if (!acquired) {
            log.info("排行榜清理任务已在其他实例执行，跳过");
            return;
        }
        try {
            doRankingCleanup();
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    private void doRankingCleanup() {
        List<String> keysToDelete = new ArrayList<>();
        LocalDate today = LocalDate.now();

        // 删除 7 天前的 daily key
        for (int i = 7; i <= 14; i++) {
            LocalDate date = today.minusDays(i);
            String key = RankingPeriod.DAILY.getKeyPrefix()
                    + date.format(DateTimeFormatter.ofPattern(RankingPeriod.DAILY.getDataPattern()));
            keysToDelete.add(key);
        }

        // 删除 5 周前的 weekly key
        for (int i = 5; i <= 9; i++) {
            LocalDate date = today.minusWeeks(i);
            String key = RankingPeriod.WEEKLY.getKeyPrefix()
                    + date.format(DateTimeFormatter.ofPattern(RankingPeriod.WEEKLY.getDataPattern()));
            keysToDelete.add(key);
        }

        // 删除 13 个月前的 monthly key
        for (int i = 13; i <= 18; i++) {
            LocalDate date = today.minusMonths(i);
            String key = RankingPeriod.MONTHLY.getKeyPrefix()
                    + date.format(DateTimeFormatter.ofPattern(RankingPeriod.MONTHLY.getDataPattern()));
            keysToDelete.add(key);
        }

        // 删除 2 年前的 yearly key
        for (int i = 2; i <= 4; i++) {
            LocalDate date = today.minusYears(i);
            String key = RankingPeriod.YEARLY.getKeyPrefix()
                    + date.format(DateTimeFormatter.ofPattern(RankingPeriod.YEARLY.getDataPattern()));
            keysToDelete.add(key);
        }

        if (!keysToDelete.isEmpty()) {
            Long deleted = stringRedisTemplate.delete(keysToDelete);
            log.info("排行榜过期 key 清理完成，尝试删除 {} 个 key，实际删除 {} 个", keysToDelete.size(), deleted);
        } else {
            log.info("排行榜无需清理");
        }
    }
}

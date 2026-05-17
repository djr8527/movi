package ljl.bilibili.search.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import ljl.bilibili.search.model.response.CursorPageResult;
import ljl.bilibili.search.model.response.RankingVO;
import ljl.bilibili.search.model.response.VideoSearchVO;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.concurrent.TimeUnit;

@Configuration
public class CacheConfig {

    @Bean
    public Cache<String, List<RankingVO>> rankingCache() {
        return Caffeine.newBuilder()
                .maximumSize(50)
                .expireAfterWrite(30, TimeUnit.SECONDS)
                .build();
    }

    @Bean
    public Cache<String, CursorPageResult<VideoSearchVO>> recommendCache() {
        return Caffeine.newBuilder()
                .maximumSize(100)
                .expireAfterWrite(5, TimeUnit.SECONDS)
                .build();
    }
}

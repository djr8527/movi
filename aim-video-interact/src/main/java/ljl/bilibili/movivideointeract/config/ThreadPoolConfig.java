package ljl.bilibili.movivideointeract.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

@Configuration
public class ThreadPoolConfig {
    // 获取服务器 CPU 核心数
    private static final int CPU_CORES = Runtime.getRuntime().availableProcessors();//获取cpu核心数

    @Bean("rebuildCacheThreadPoolExecutor")
    public ThreadPoolTaskExecutor rebuildCacheThreadPoolExecutor(){
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

        // --- 1. 核心线程数 ---
        // IO密集型任务（查库），建议设置为 2N + 1 或 4N
        executor.setCorePoolSize(CPU_CORES * 2+1);

        // --- 2. 最大线程数 ---
        // 允许突发流量，但不宜过大，防止数据库连接池被打爆
        executor.setMaxPoolSize(CPU_CORES * 4);
        // --- 3. 队列容量 ---
        executor.setQueueCapacity(500);
        // --- 4. 线程前缀 ---
        executor.setThreadNamePrefix("cache-rebuild-");
        // --- 5. 拒绝策略  ---
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.DiscardPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.initialize();
        return executor;
    }

    @Bean("buildCommentResponsePoolExecutor")
    public ThreadPoolTaskExecutor buildCommentResponsePoolExecutor(){
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

        // --- 1. 核心线程数 ---
        // IO密集型任务（查库），建议设置为 2N + 1 或 4N
        executor.setCorePoolSize(CPU_CORES * 2+1);

        // --- 2. 最大线程数 ---
        // 允许突发流量，但不宜过大，防止数据库连接池被打爆
        executor.setMaxPoolSize(CPU_CORES * 4);
        // --- 3. 队列容量 ---
        executor.setQueueCapacity(500);
        // --- 4. 线程前缀 ---
        executor.setThreadNamePrefix("comment-response-build-");
        // --- 5. 拒绝策略  ---
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.DiscardPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.initialize();
        return executor;
    }

    @Bean("hotRebuildPoolExecutor")
    public ThreadPoolTaskExecutor hotRebuildPoolExecutor(){
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

        // --- 1. 核心线程数 ---
        // IO密集型任务（查库），建议设置为 2N + 1 或 4N
        executor.setCorePoolSize(CPU_CORES * 2+1);

        // --- 2. 最大线程数 ---
        // 允许突发流量，但不宜过大，防止数据库连接池被打爆
        executor.setMaxPoolSize(CPU_CORES * 4);
        // --- 3. 队列容量 ---
        executor.setQueueCapacity(500);
        // --- 4. 线程前缀 ---
        executor.setThreadNamePrefix("comment-response-build-");
        // --- 5. 拒绝策略  ---
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.DiscardPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.initialize();
        return executor;
    }

    /**
     * BFF 聚合专用线程池
     * 用于视频详情页等多数据源并行聚合，CallerRunsPolicy 保证高负载时不丢请求
     */
    @Bean("bffAggregationExecutor")
    public ThreadPoolTaskExecutor bffAggregationExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(CPU_CORES * 2);
        executor.setMaxPoolSize(CPU_CORES * 4);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("bff-aggregation-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.initialize();
        return executor;
    }
}

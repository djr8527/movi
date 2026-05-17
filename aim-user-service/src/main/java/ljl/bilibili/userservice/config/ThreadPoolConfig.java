package ljl.bilibili.userservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

@Configuration
public class ThreadPoolConfig {
    // 获取服务器 CPU 核心数
    private static final int CPU_CORES = Runtime.getRuntime().availableProcessors();//获取cpu核心数

    @Bean("userProfileAggThreadPoolExecutor")
    public ThreadPoolTaskExecutor userProfileAggThreadPoolExecutor(){
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(8*CPU_CORES);
        executor.setMaxPoolSize(16*CPU_CORES);
        executor.setQueueCapacity(500);//允许少量排队
        // 4. 线程前缀 (方便排查日志)
        executor.setThreadNamePrefix("user-profile-agg-");
        // 5. 拒绝策略 = 交给主线程执行
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.initialize();
        return executor;
    }
}

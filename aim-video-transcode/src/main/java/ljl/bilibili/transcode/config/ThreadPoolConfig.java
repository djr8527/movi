package ljl.bilibili.transcode.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

@Configuration
public class ThreadPoolConfig {
    // 获取服务器 CPU 核心数
    private static final int CPU_CORES = Runtime.getRuntime().availableProcessors();

    @Bean("smallFileTranscodeExecutor")
    public ThreadPoolTaskExecutor transcodeSmallFileExecutor(){
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(CPU_CORES+1);
        executor.setMaxPoolSize(CPU_CORES+1);
        executor.setQueueCapacity(20);//允许少量排队
        // 4. 线程前缀 (方便排查日志)
        executor.setThreadNamePrefix("small-file-transcode-");
        // 5. 拒绝策略 = AbortPolicy (直接抛异常)
        // 队列满了必须抛异常，让 MQ 知道“我忙不过来了”，触发 MQ 的重试机制
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(60);
        executor.initialize();
        return executor;
    }

    @Bean("bigFileTranscodeExecutor")
    public ThreadPoolTaskExecutor transcodeBigFileExecutor(){
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(0);//不积压任务在JVM内存，拿到任务直接运行，避免oom
        // 4. 线程前缀 (方便排查日志)
        executor.setThreadNamePrefix("big-file-transcode-");
        // 5. 拒绝策略 = AbortPolicy (直接抛异常)
        // 队列满了必须抛异常，让 MQ 知道”我忙不过来了”，触发 MQ 的重试机制
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(120);
        executor.initialize();
        return executor;
    }
}

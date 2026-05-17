package ljl.bilibili.movicommonmq.service;

import lombok.extern.slf4j.Slf4j;
import javax.annotation.Resource;

@Slf4j
public abstract class BaseRetryJob {
    @Resource
    private MessageRetryManager messageRetryManager;

    protected void doRetry(String redisKey,String jobName){
        messageRetryManager.executeRetry(redisKey,jobName);
    }

    protected abstract void retryTask();
}

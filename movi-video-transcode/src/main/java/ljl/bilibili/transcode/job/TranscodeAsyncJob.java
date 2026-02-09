package ljl.bilibili.transcode.job;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.transcode.entity.TranscodeTask;
import ljl.bilibili.transcode.service.TranscodeService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.List;

@Slf4j
@Component
public class TranscodeAsyncJob {

    @Resource
    private TranscodeService transcodeService;
    @Resource(name = "bigFileTranscodeExecutor")
    private ThreadPoolTaskExecutor executor;

    @XxlJob("transcodeAsync")
    public void doTranscodeAsync() {

        int activeCount = executor.getActiveCount();
        int maxPoolSize = executor.getMaxPoolSize();
        int remain = maxPoolSize - activeCount;
        if(remain<=0){
            XxlJobHelper.log("机器满载 (Active:{}/{})，本轮暂停拉取", activeCount, maxPoolSize);
            return;
        }

        // 1. 解析动态参数
        String param = XxlJobHelper.getJobParam();
        int limit = 1; // 默认值
        if (StrUtil.isNotBlank(param)) {
            try {
                limit = Math.min(Integer.parseInt(param), remain);
            } catch (NumberFormatException e) {
                log.error("参数格式错误，使用默认值 1");
            }
        }

        // 2. 获取分片参数
        int shardIndex = XxlJobHelper.getShardIndex();
        int shardTotal = XxlJobHelper.getShardTotal();

        log.info("开始拉取任务，分片[{}/{}], 计划拉取: {}", shardIndex, shardTotal, limit);

        // 3. 拉取任务
        List<TranscodeTask> taskList = transcodeService.getTranscodeTasksByStatus(
                TranscodeStatus.WAITING_BIGFILE,
                limit,
                shardTotal,
                shardIndex);

        if (CollUtil.isEmpty(taskList)) {
            log.info("当前分片无待处理任务");
            return;
        }
        // 同步修改状态
        transcodeService.updateStatus(taskList,TranscodeStatus.PROCESSING_BIGFILE);

        // 4. 线程池并行处理
        for (TranscodeTask task : taskList) {
            executor.submit(()->{
                try {
                    // 异步提交任务
                    transcodeService.executeTranscode(task);
                } catch (Exception e) {
                    // 处理失败回滚状态
                    transcodeService.updateStatus(Collections.singletonList(task),TranscodeStatus.WAITING_BIGFILE);
                    throw new RuntimeException(e);
                }
            });
        }
    }
}

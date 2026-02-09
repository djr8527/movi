package ljl.bilibili.transcode.job;

import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import ljl.bilibili.transcode.entity.TranscodeTask;
import ljl.bilibili.transcode.mapper.TranscodeTaskMapper;
import ljl.bilibili.transcode.service.TranscodeService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Slf4j
@Component
public class TranscodeAsyncCompensateJob {
    @Resource
    private TranscodeService transcodeService;

    @XxlJob("transcodeAsyncCompensateJob")
    public void compensateJob() {
        try {
            int rows = transcodeService.resetDeadTask();
            if (rows > 0) {
                XxlJobHelper.log("发现并重置僵尸任务: {} 个", rows);
                log.warn("发现并重置僵尸任务: {} 个", rows); // warn级别引起注意
            } else {
                log.debug("暂无僵尸任务");
            }
        } catch (Exception e) {
            log.error("执行僵尸任务补偿时数据库异常", e);
            throw new RuntimeException(e);
        }
    }
}



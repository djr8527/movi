package ljl.bilibili.video.job;

import com.xxl.job.core.handler.annotation.XxlJob;
import ljl.bilibili.movicommonmq.constant.MqConstant;
import ljl.bilibili.movicommonmq.service.BaseRetryJob;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class TranscodeRetryJob extends BaseRetryJob {

    @XxlJob("transcodeRetryJob")
    @Override
    public void retryTask(){
        super.doRetry(MqConstant.MQ_PRODUCER_RETRY_KEY_TRANSCODE,"转码消息重试发送");
    }
}
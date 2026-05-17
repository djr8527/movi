package ljl.bilibili.transcode.job;

import com.xxl.job.core.handler.annotation.XxlJob;
import ljl.bilibili.movicommonmq.constant.MqConstant;
import ljl.bilibili.movicommonmq.service.BaseRetryJob;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class TranscodeCallbackRetryJob extends BaseRetryJob {

    @XxlJob("transcodeCallbackRetryJob")
    @Override
    protected void retryTask() {
        super.doRetry(MqConstant.MQ_PRODUCER_RETRY_KEY_TRANSCODE_CALLBACK,"转码消息回调重试发送");
    }
}

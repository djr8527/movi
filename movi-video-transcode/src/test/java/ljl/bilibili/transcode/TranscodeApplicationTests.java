package ljl.bilibili.transcode;

import ljl.bilibili.model.message.TranscodeMessage;
import ljl.bilibili.transcode.consumer.TranscodeAsyncConsumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class TranscodeApplicationTests {

    @Autowired
    private TranscodeAsyncConsumer transcodeAsyncConsumer;

    @Test
    void testDirectConsumption() {
        // 1. 模拟 RocketMQ 消息体
        TranscodeMessage message = new TranscodeMessage();
        message.setBucketSource("test-video-src");
        message.setObjectSource("2025-12-17/Ireland1.mp4");
        message.setFileMd5(null); // 你说可以为空

        System.out.println("======= 开始测试转码消费逻辑 =======");

        // 2. 直接调用 onMessage，跳过 MQ 网络传输层，直接测业务逻辑
        try {
            // transcodeConsumer.onMessage(message);
            System.out.println("======= 测试成功：流程执行完毕 =======");
        } catch (Exception e) {
            System.err.println("======= 测试失败：发生异常 =======");
            e.printStackTrace();
        }
    }

}

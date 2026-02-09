package ljl.bilibili.video.consumer;

import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.common.message.Message;
import org.apache.rocketmq.spring.autoconfigure.RocketMQAutoConfiguration;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.listener.Topic;

import javax.annotation.Resource;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@Slf4j
@SpringBootTest
class DemoConsumerTest {

    @Autowired // 2. 注入真的 Template，不是 Mock
    private RocketMQTemplate rocketMQTemplate;

    // 假设你的消费者监听的是这个 Topic
    private static final String TOPIC = "demo-topic-10";

    @BeforeEach
    void setUp() {
        // 每次测试前，把那个倒计时锁重置为 10
        // (前提是你的 DemoConsumer 里有 resetLatch 方法)
        DemoConsumer.resetLatch(10);
    }

    @Test
    void testSendAndConsume() throws InterruptedException {
        log.info("=== 🚀 开始发送 10 条消息 ===");

        for (int i = 0; i < 10; i++) {
            String msg = "Hello Real MQ-" + i;
            // 3. 这里的 convertAndSend 是真发，消息会飞到你的 9876 端口
            rocketMQTemplate.convertAndSend(TOPIC, msg);
            log.info("已发送: {}", msg);
        }

        log.info("=== ⏳ 发送完毕，等待消费者自动消费... ===");

        // 4. 阻塞等待。
        // 原理：真实的消费者(DemoConsumer)收到消息后，会执行 latch.countDown()
        // 这里最多等 10 秒
        boolean isFinished = DemoConsumer.latch.await(20, TimeUnit.SECONDS);

        if (isFinished) {
            log.info("✅ 测试通过！成功消费了 10 条消息。");
        } else {
            log.error("❌ 测试失败！超时了，消费者没处理完。");
            log.error("可能原因：1.Topic写错了 2.NameServer连不上 3.消费者Bean没扫描到");
        }

        Assertions.assertTrue(isFinished);
    }
}
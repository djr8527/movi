package ljl.bilibili.video.consumer;

import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.stereotype.Component;

import java.util.concurrent.CountDownLatch;

@Slf4j
@Component // 👈 千万别漏了这个
@RocketMQMessageListener(topic = "demo-topic-10", consumerGroup = "test-group")
public class DemoConsumer implements RocketMQListener<String> {

    // 静态的锁，方便测试类访问
    public static CountDownLatch latch = new CountDownLatch(10);

    @Override
    public void onMessage(String message) {
        log.info("😋 收到消息: {}", message);
        // 👇 必须减 1，不然测试类永远在等
        latch.countDown();
    }

    // 重置方法
    public static void resetLatch(int count) {
        latch = new CountDownLatch(count);
    }
}

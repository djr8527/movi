package ljl.bilibili.movivideointeract.util;

import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StatLocalBufferTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private RedisConnection redisConnection;

    @InjectMocks
    private StatLocalBuffer statLocalBuffer;

    @Mock
    private ScheduledExecutorService scheduledExecutor; // 1. 定义一个 Mock 的线程池

    @BeforeEach
    void setUp() {
        System.out.println("\n🟢 [Test Setup] 初始化 Mock Redis 管道...");

        // 关键修改：加上 lenient()
        // 告诉 Mockito：这个规则可能不会在每个测试方法里都用到（比如 testInit 就不用），别报错。
        lenient().when(redisTemplate.executePipelined(any(RedisCallback.class)))
                .thenAnswer(invocation -> {
                    // System.out.println("...日志...");
                    RedisCallback callback = invocation.getArgument(0);
                    return callback.doInRedis(redisConnection);
                });
    }


    @Test
    @DisplayName("测试 Init：验证定时任务是否正确提交")
    void testInit() {
        // 1. 【黑魔法】用反射把 Service 里那个真实的线程池，替换成我们 Mock 的线程池
        // 否则我们无法验证 scheduleAtFixedRate 是否被调用
        ReflectionTestUtils.setField(statLocalBuffer, "scheduledExecutor", scheduledExecutor);

        // 2. 手动调用 init (因为没启动 Spring 容器，@PostConstruct 不会自动执行)
        statLocalBuffer.init();

        // 3. 验证：线程池是否收到了一个“每秒执行一次”的任务？
        verify(scheduledExecutor, times(1)).scheduleAtFixedRate(
                any(Runnable.class), // 任务本体
                eq(1L),              // initialDelay
                eq(1L),              // period
                eq(TimeUnit.SECONDS) // unit
        );
        System.out.println("✅ Init 测试通过：定时任务已提交");
    }

    @Test
    @DisplayName("补充覆盖率：测试 BufferEntry 的 Lombok 生成方法")
    void testBufferEntryLombok() {
        StatLocalBuffer.BufferEntry entry1 = new StatLocalBuffer.BufferEntry();
        StatLocalBuffer.BufferEntry entry2 = new StatLocalBuffer.BufferEntry();

        // 触发 setter/getter
        entry1.setLastModifiedTime(123L);
        assertEquals(123L, entry1.getLastModifiedTime());

        // 触发 equals 和 hashCode
        assertEquals(entry1, entry1); // 自己跟自己比
        assertNotEquals(entry1, entry2); // 跟别人比
        assertNotEquals(entry1, null);
        assertNotEquals(entry1, new Object());

        entry1.hashCode();

        // 触发 toString
        assertNotNull(entry1.toString());
    }

    @Test
    @DisplayName("测试 Destroy：验证停机刷盘和线程池关闭")
    void testDestroy() throws InterruptedException {
        // 1. 准备环境
        // 替换线程池 Mock
        ReflectionTestUtils.setField(statLocalBuffer, "scheduledExecutor", scheduledExecutor);
        // 模拟 shutdown 行为（非必须，但在严格模式下是个好习惯）
        when(scheduledExecutor.awaitTermination(anyLong(), any())).thenReturn(true);

        // 2. 插入一些“遗留数据”，验证 destroy 时是否会把它们刷出去
        statLocalBuffer.increment(BizContentType.BIZ_VIDEO, InteractOperationType.OPERATION_LIKE, 888L, 10);

        // 确保 buffer 里有东西
        Map<String, Object> bufferMap = (Map<String, Object>) ReflectionTestUtils.getField(statLocalBuffer, "buffer");
        assertFalse(bufferMap.isEmpty());

        // 3. 手动调用 destroy (模拟 Spring 关闭容器)
        statLocalBuffer.destroy();

        // 4. 【验证核心逻辑】

        // A. 验证是否执行了“最后一次刷盘”
        // 检查 Redis 是否收到了那 10 个点赞
        verify(redisConnection, atLeastOnce()).hIncrBy(
                argThat(bytes -> new String(bytes).contains("888")), // Key 包含 ID
                any(),
                eq(10L) // Value
        );

        // B. 验证线程池是否执行了关闭流程
        verify(scheduledExecutor, times(1)).shutdown(); // 必须调用 shutdown
        verify(scheduledExecutor, times(1)).awaitTermination(30, TimeUnit.SECONDS); // 必须等待任务结束

        // C. 验证本地 Buffer 是否被清空
        assertTrue(bufferMap.isEmpty(), "Destroy 后本地 Buffer 应该被清空");

        System.out.println("✅ Destroy 测试通过：最后一次刷盘成功，线程池已关闭");
    }

    @Test
    @DisplayName("测试正常计数与刷盘：应该发送正确的Redis命令")
    void testIncrementAndFlush() {
        System.out.println("🚀 [Start] testIncrementAndFlush");

        // 1. 模拟业务操作
        System.out.println("  👉 步骤1: 模拟业务操作 (Video:Like=5, Comment:Collect=1)");
        statLocalBuffer.increment(BizContentType.BIZ_VIDEO, InteractOperationType.OPERATION_LIKE, 1001L, 5);
        statLocalBuffer.increment(BizContentType.BIZ_COMMENT, InteractOperationType.OPERATION_COLLECT, 2002L, 1);

        // 2. 触发刷盘
        System.out.println("  👉 步骤2: 触发 flushToRedis()...");
        ReflectionTestUtils.invokeMethod(statLocalBuffer, "flushToRedis");

        // 3. 验证 Redis 行为
        System.out.println("  👉 步骤3: 验证 Redis 命令是否正确发送...");

        // --- 验证 Video ---
        verify(redisConnection, times(1)).hIncrBy(
                // 1. 匹配 View Key
                argThat(bytes -> {
                    String key = new String(bytes);
                    // 打印实际收到的 Key，方便调试
                    if (key.contains("stats:view") && key.contains("biz_video")) {
                        System.out.println("    ✅ [Verify Video] 检查 Key: " + key);
                        return key.contains("1001");
                    }
                    return false;
                }),
                // 2. 匹配 Field
                argThat(bytes -> {
                    String field = new String(bytes);
                    if ("like".equals(field)) {
                        System.out.println("    ✅ [Verify Video] 检查 Field: " + field);
                        return true;
                    }
                    return false;
                }),
                // 3. 匹配数值
                eq(5L)
        );

        // --- 验证 Comment ---
        verify(redisConnection, times(1)).hIncrBy(
                argThat(bytes -> {
                    String key = new String(bytes);
                    if (key.contains("stats:view") && key.contains("biz_comment")) {
                        System.out.println("    ✅ [Verify Comment] 检查 Key: " + key);
                        return key.contains("2002");
                    }
                    return false;
                }),
                argThat(bytes -> {
                    // 这里不做严格打印，只要过了就行
                    return true;
                }),
                eq(1L)
        );

        // 4. 验证本地 Buffer 清空
        System.out.println("  👉 步骤4: 验证本地 Buffer 计数器是否重置");
        Map<String, Object> bufferMap = (Map<String, Object>) ReflectionTestUtils.getField(statLocalBuffer, "buffer");
        assertNotNull(bufferMap);
        Object entry = bufferMap.values().iterator().next();
        long sum = (long) ReflectionTestUtils.invokeMethod(entry, "sumThenReset");

        System.out.println("    🔍 本地剩余计数 (期望0): " + sum);
        assertEquals(0L, sum, "刷盘后本地计数器应该归零");
        System.out.println("🏁 [End] testIncrementAndFlush 测试通过");
    }

    @Test
    @DisplayName("测试冷数据清理：超过24小时无变化应该被移除")
    void testEviction() {
        System.out.println("🚀 [Start] testEviction");

        // 1. 插入数据
        System.out.println("  👉 步骤1: 写入数据 1 次");
        statLocalBuffer.increment(BizContentType.BIZ_VIDEO, InteractOperationType.OPERATION_LIKE, 1001L, 1);

        // 2. 第一次刷盘
        System.out.println("  👉 步骤2: 第一次 Flush (为了让 delta=0)");
        ReflectionTestUtils.invokeMethod(statLocalBuffer, "flushToRedis");

        // 3. 篡改时间
        System.out.println("  👉 步骤3: 反射篡改时间为 25小时前 (模拟过期)");
        Map<String, Object> bufferMap = (Map<String, Object>) ReflectionTestUtils.getField(statLocalBuffer, "buffer");
        Object entry = bufferMap.values().iterator().next();
        long oldTime = System.currentTimeMillis() - (25 * 60 * 60 * 1000L);
        ReflectionTestUtils.setField(entry, "lastModifiedTime", oldTime);

        // 4. 再次刷盘
        System.out.println("  👉 步骤4: 第二次 Flush (触发清理逻辑)");
        // 清除之前的 Redis 记录，确保这次是从 0 开始统计
        clearInvocations(redisConnection);
        ReflectionTestUtils.invokeMethod(statLocalBuffer, "flushToRedis");

        // 5. 验证 Map 为空
        System.out.println("  👉 步骤5: 验证 Map 是否为空");
        System.out.println("    🔍 当前 Map 大小: " + bufferMap.size());
        assertTrue(bufferMap.isEmpty(), "超过24小时的冷数据应该被从 Map 中移除");

        // 6. 验证没有 Redis 操作
        System.out.println("  👉 步骤6: 验证没有发送 Redis 命令");
        verifyNoInteractions(redisConnection);
        System.out.println("🏁 [End] testEviction 测试通过");
    }

    @Test
    @DisplayName("测试：数据虽然过期，但突然有新写入，应该正常刷盘")
    void testDoubleCheck() {
        System.out.println("🚀 [Start] testDoubleCheck");

        // 1. 准备阶段
        System.out.println("  👉 步骤1: 写入初始数据");
        statLocalBuffer.increment(BizContentType.BIZ_VIDEO, InteractOperationType.OPERATION_LIKE, 999L, 1);

        // 2. 第一次刷盘
        System.out.println("  👉 步骤2: 第一次 Flush (delta 归零)");
        ReflectionTestUtils.invokeMethod(statLocalBuffer, "flushToRedis");

        // 清除 Mockito 记录
        System.out.println("  🧹 [Mockito] 清除历史调用记录");
        clearInvocations(redisConnection);

        // 3. 获取 Entry
        Map<String, Object> bufferMap = (Map<String, Object>) ReflectionTestUtils.getField(statLocalBuffer, "buffer");
        Object entry = bufferMap.values().iterator().next();

        // 4. 篡改时间
        System.out.println("  👉 步骤3: 篡改时间为过期");
        long oldTime = System.currentTimeMillis() - (25 * 60 * 60 * 1000L);
        ReflectionTestUtils.setField(entry, "lastModifiedTime", oldTime);

        // 5. 模拟并发写入
        System.out.println("  👉 步骤4: 模拟并发写入 (反射调用 add(1))");
        ReflectionTestUtils.invokeMethod(entry, "add", 1);

        // 6. 第二次刷盘
        System.out.println("  👉 步骤5: 第二次 Flush (期望：虽然过期，但有新数据，所以要写入)");
        ReflectionTestUtils.invokeMethod(statLocalBuffer, "flushToRedis");

        // 7. 验证
        System.out.println("  👉 步骤6: 验证 Redis 命令次数 (View + Inc 共2次)");
        verify(redisConnection, times(2)).hIncrBy(
                argThat(bytes -> {
                    String key = new String(bytes);
                    System.out.println("    ✅ [Verify] 捕获到写入 Key: " + key);
                    return true;
                }),
                any(),
                eq(1L) // 验证值是 1
        );
        System.out.println("🏁 [End] testDoubleCheck 测试通过");
    }
}
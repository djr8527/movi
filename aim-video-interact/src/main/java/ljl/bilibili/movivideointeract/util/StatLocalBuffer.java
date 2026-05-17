package ljl.bilibili.movivideointeract.util;

import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.ReturnType;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import javax.annotation.Resource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;

import static ljl.bilibili.movivideointeract.constant.InteractConstant.DELIMITER;
import static ljl.bilibili.movivideointeract.constant.InteractConstant.EVICTION_THRESHOLD;

/**
 * 统计数据本地缓存
 * 支持多维度计数缓存
 * 定时将技术刷到redis中，降低redis压力
 */
@Component
@Slf4j
public class StatLocalBuffer {

    @Resource
    private StringRedisTemplate stringRedisTemplate;
    // Key 格式: "{bizType}:{opType}:id",多维度支持,线程安全
    private final Map<String, BufferEntry> buffer = new ConcurrentHashMap<>();
    // 单线程定时任务线程池
    private final ScheduledExecutorService scheduledExecutor = Executors.newSingleThreadScheduledExecutor();

    // 用于在内存中缓存 Redis 返回的脚本签名 (SHA1)
    private byte[] likeScriptSha1Bytes;
    // 脚本文件路径
    private static final String SCRIPT_PATH = "scripts/flush_localbuffer_to_redis.lua";

    @PostConstruct
    public void init() {
        initScripts();
        scheduledExecutor.scheduleAtFixedRate(this::flushToRedisSafe, 1, 1, TimeUnit.SECONDS);
    }

    /**
     * 加载 Lua 脚本
     */
    public void initScripts() {
        try {
            ClassPathResource resource = new ClassPathResource(SCRIPT_PATH);
            String scriptText = StreamUtils.copyToString(resource.getInputStream(), StandardCharsets.UTF_8);

            // 获取 SHA1
            String sha1 = stringRedisTemplate.execute((RedisCallback<String>) connection ->
                    connection.scriptLoad(scriptText.getBytes(StandardCharsets.UTF_8))
            );

            if (sha1 != null) {
                this.likeScriptSha1Bytes = sha1.getBytes(StandardCharsets.UTF_8);
                log.info("Lua脚本预加载成功，SHA1: {}", sha1);
            }
        } catch (IOException e) {
            throw new RuntimeException("Lua脚本加载失败", e);
        }
    }

    /**
     * 优雅关闭（应用停机时执行最后一次刷盘）
     */
    @PreDestroy
    public void destroy() {
        log.info("开始关闭StatLocalBuffer，执行最后一次刷盘");
        // 1. 执行最后一次刷盘，确保本地计数不丢失
        flushToRedisSafe();
        // 2. 关闭线程池
        scheduledExecutor.shutdown();
        try {
            if (!scheduledExecutor.awaitTermination(30, TimeUnit.SECONDS)) {
                scheduledExecutor.shutdownNow();
                log.warn("强制关闭StatLocalBuffer线程池");
            }
        } catch (InterruptedException e) {
            scheduledExecutor.shutdownNow();
            Thread.currentThread().interrupt();
            log.error("关闭线程池被中断", e);
        }
        // 3. 清空缓冲
        buffer.clear();
        log.info("StatLocalBuffer关闭完成");
    }

    /**
     * 通用计数入口
     *
     * @param bizType       业务类型：视频、评论、用户等等
     * @param operationType 操作类型：点赞、播放、评论、收藏等等
     * @param bizId         业务id
     * @param count         业务计数
     */
    public void increment(BizContentType bizType, InteractOperationType operationType, Long bizId, int count) {
        String key = String.join(DELIMITER, bizType.getDesc(), operationType.getDesc(), Long.toString(bizId));
        buffer.computeIfAbsent(key, k -> new BufferEntry()).add(count);
    }

    /**
     * 安全刷盘：redis重启后，sha1脚本签名丢失，通过重新加载脚本签名，实现安全刷盘
     */
    private void flushToRedisSafe(){
        try {
            flushToRedis();
        } catch (Exception e) {
            if(isNoScriptError(e)){
                log.warn("检测到Redis脚本丢失(NOSCRIPT)，正在重新加载并重试...");
                initScripts(); // 重新加载
                try {
                    flushToRedis();
                    log.info("Redis脚本重载并重试成功");
                } catch (Exception retryEx) {
                    log.error("Redis脚本重载后依然失败，本次刷盘放弃", retryEx);
                }
            }else {
                log.error("执行本地缓存刷盘失败", e);
            }
        }
    }

    /**
     * 判断是为NoScript异常
     */
    private boolean isNoScriptError(Exception e) {
        Throwable cause = e;
        while(cause!=null){
            String msg = cause.getMessage();
            if(msg!=null && msg.contains("NOSCRIPT")){
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    private void flushToRedis() {
        if (buffer.isEmpty()) return;
        stringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            Iterator<Map.Entry<String, BufferEntry>> iterator = buffer.entrySet().iterator();
            long now = System.currentTimeMillis();
            while (iterator.hasNext()) {
                Map.Entry<String, BufferEntry> mapEntry = iterator.next();

                String key = mapEntry.getKey();
                BufferEntry entry = mapEntry.getValue();

                long delta = entry.sumThenReset();

                if (delta == 0) {
                    // 超过24小时计数没变化的key，认为是冷数据，将key清除（清除本地缓存中的冷数据，避免浪费内存）
                    if (now - entry.getLastModifiedTime() >= EVICTION_THRESHOLD) {
                        if(buffer.remove(key,entry)){
                            long strategyCount = entry.sumThenReset();
                            if (strategyCount > 0) {//删除瞬间有人写入（双重保证）
                                writeToRedis(connection, key, strategyCount);
                            }
                        }
                    }
                    continue;
                }
                writeToRedis(connection, key, delta);
            }
            return null;
        });
    }

    // redis写入
    private void writeToRedis(RedisConnection connection, String key, long delta) {
        String[] keyStrArr = key.split(DELIMITER);
        if (keyStrArr.length < 3) {
            log.error("发现格式错误的Key: {}", key);
            return;
        }

        BizContentType bizType = BizContentType.getTypeByDesc(keyStrArr[0]);
        InteractOperationType operationType = InteractOperationType.getTypeByDesc(keyStrArr[1]);
        Long bizId = Long.parseLong(keyStrArr[2]);

        // --- 准备 KEYS (必须是 byte[][]) ---
        byte[] viewKey = RedisKeyUtils.getKeyStatsView(bizType, bizId).getBytes(StandardCharsets.UTF_8);
        byte[] incKey = RedisKeyUtils.getKeyStatsInc(bizType, bizId).getBytes(StandardCharsets.UTF_8);
        byte[] dirtyKey = RedisKeyUtils.getKeyStatsDirty(bizType).getBytes(StandardCharsets.UTF_8);

        // --- 准备 ARGV (必须是 byte[][]) ---
        byte[] field = RedisKeyUtils.getFieldStats(operationType).getBytes(StandardCharsets.UTF_8);
        byte[] deltaBytes = String.valueOf(delta).getBytes(StandardCharsets.UTF_8); // 增量缓存 ，纯计数
        byte[] ttlBytes = String.valueOf(RedisKeyUtils.getExpireTimeStatsViewPhysics()).getBytes(StandardCharsets.UTF_8);
        byte[] bizIdBytes = bizId.toString().getBytes(StandardCharsets.UTF_8);

        // --- 在 Pipeline 中执行 Lua ---
        // 参数说明：脚本字节, 返回类型, KEYS 数量, 所有的 KEYS 和 ARGV 扁平化排列
        connection.evalSha(
                likeScriptSha1Bytes,
                ReturnType.INTEGER,
                3,
                viewKey, incKey, dirtyKey, // KEYS[1], KEYS[2], KEYS[3]
                field, deltaBytes, ttlBytes, bizIdBytes // ARGV[1], ARGV[2], ARGV[3], ARGV[4]
        );
    }

    @Data
    static class BufferEntry {
        LongAdder adder;//计数器
        volatile long lastModifiedTime;//记录最后修改时间,用于解决内存泄漏问题，超过一定时间没有变化的key要清理掉,一变化其他线程就要知道，避免误删除

        BufferEntry() {
            this.adder = new LongAdder();
            this.lastModifiedTime = System.currentTimeMillis();
        }

        public void add(int count) {
            adder.add(count);
            lastModifiedTime = System.currentTimeMillis();
        }

        public long sumThenReset() {
            return adder.sumThenReset();
        }
    }
}

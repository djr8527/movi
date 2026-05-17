package ljl.bilibili.movivideointeract.util;

import cn.hutool.core.util.RandomUtil;
import ljl.bilibili.util.LuaUtil;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

@Component
public class RedisLockUtil {
    @Resource(name = "unlockScript")
    private DefaultRedisScript<Long> unlockScript;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private LuaUtil luaUtil;
    /**
     * 尝试获取互斥锁
     */
    public boolean tryLock(String key, String value) {
        int randomExpireTime = 30+ RandomUtil.randomInt(0,5);
        return Boolean.TRUE.equals(stringRedisTemplate.opsForValue().setIfAbsent(key, value, randomExpireTime, TimeUnit.SECONDS));
    }

    /**
     * 释放锁
     */
    public void unlock(String key, String value) {
        luaUtil.executeScript(unlockScript, Collections.singletonList(key), value);
    }
}

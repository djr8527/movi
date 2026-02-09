package ljl.bilibili.util;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.List;

@Component
public class LuaUtil {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 封装 execute 方法，自动将所有 args 转为 String
     */
    public <T> T executeScript(RedisScript<T> script, List<String> keys, Object... args){
        // 1. 自动将 Object[] 转换为 String[]
        Object[] stringArgs = new String[args.length];
        for (int i = 0; i < args.length; i++) {
            stringArgs[i] = String.valueOf(args[i]);
        }

        // 2. 调用原生方法
        return stringRedisTemplate.execute(script, keys, stringArgs);
    }

    /**
     * ✅ 新增：专门处理 List 参数的重载方法
     */
    public <T> T executeScriptList(RedisScript<T> script, List<String> keys, List<?> args) {
        // 直接把 List 转成数组，再调 stringRedisTemplate
        // StringRedisTemplate 内部需要的也是 String[] (或 byte[])，这里转一下最稳
        String[] stringArgs = new String[args.size()];
        for (int i = 0; i < args.size(); i++) {
            stringArgs[i] = String.valueOf(args.get(i));
        }
        return stringRedisTemplate.execute(script, keys, (Object[]) stringArgs);
    }
}

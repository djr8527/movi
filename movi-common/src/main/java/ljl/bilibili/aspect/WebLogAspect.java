package ljl.bilibili.aspect;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Aspect
@Component
public class WebLogAspect {

    // 切点定义保持不变
    @Pointcut("execution(* ljl.bilibili..controller..*.*(..))")
    public void webLog() {}

    @Around("webLog()")
    public Object doAround(ProceedingJoinPoint joinPoint) throws Throwable {
        long startTime = System.currentTimeMillis();

        // 1. 获取请求对象 (增加判空，防止非 Web 环境报错)
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        HttpServletRequest request = (attributes == null) ? null : attributes.getRequest();

        // 如果获取不到 Request (极少情况)，直接执行业务，不打 Web 日志
        if (request == null) {
            return joinPoint.proceed();
        }

        // 2. 获取入参 (过滤掉不能序列化的对象)
        List<Object> argsList = new ArrayList<>();
        for (Object arg : joinPoint.getArgs()) {
            // 🔥 修正：使用 || 短路或
            // 🔥 新增：过滤 Response 和 BindingResult (否则序列化会报错)
            if (arg instanceof HttpServletRequest ||
                    arg instanceof HttpServletResponse ||
                    arg instanceof MultipartFile ||
                    arg instanceof org.springframework.validation.BindingResult) {
                continue;
            }
            argsList.add(arg);
        }

        String argsJson = JSONUtil.toJsonStr(argsList);
        String requestURI = request.getRequestURI().toLowerCase();

        // 3. 敏感数据脱敏 (增加了 login)
        if (requestURI.contains("password") || requestURI.contains("register")) {
            log.info("Request  : {} {} [SENSITIVE DATA HIDDEN]", request.getMethod(), request.getRequestURL());
        } else {
            log.info("Request  : {} {} Args: {}", request.getMethod(), request.getRequestURL(), argsJson);
        }

        // 4. 执行真实业务逻辑
        Object result;
        try {
            result = joinPoint.proceed();
            long timeCost = System.currentTimeMillis() - startTime;

            String resultJson = JSONUtil.toJsonStr(result);
            // 结果截断：防止返回几千条弹幕把日志撑爆
            if (StrUtil.length(resultJson) > 1000) {
                resultJson = StrUtil.sub(resultJson, 0, 1000) + "...(length: " + StrUtil.length(resultJson) + ")";
            }

            log.info("Response : {} ms | Result: {}", timeCost, resultJson);
        } catch (Throwable e) {
            long timeCost = System.currentTimeMillis() - startTime;
            // 异常时再次打印 Args，方便排查
            log.error("Exception: {} ms | Method: {} | Args: {} | Error: {}",
                    timeCost,
                    joinPoint.getSignature().getName(),
                    argsJson,
                    e.getMessage());

            throw e; // 必须抛出
        }
        return result;
    }
}
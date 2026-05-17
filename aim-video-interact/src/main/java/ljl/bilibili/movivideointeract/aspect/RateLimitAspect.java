package ljl.bilibili.movivideointeract.aspect;

import com.github.houbb.heaven.util.secrect.Md5Util;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.enums.BusinessCode;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.movivideointeract.common.annotation.RateLimit;
import ljl.bilibili.movivideointeract.util.IpUtils;
import ljl.bilibili.util.LuaUtil;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.Expression;
import org.springframework.expression.ParseException;
import org.springframework.expression.common.TemplateParserContext;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;

/**
 * 通用限流切面类
 */
@Aspect
@Component
@Slf4j
public class RateLimitAspect {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    // SpEL 解析器
    private final SpelExpressionParser parser = new SpelExpressionParser();
    private final DefaultParameterNameDiscoverer nameDiscoverer = new DefaultParameterNameDiscoverer();
    private final TemplateParserContext templateParserContext = new TemplateParserContext("#{", "}");

    @Around("@annotation(rateLimit)")
    public Object rateLimit(ProceedingJoinPoint joinPoint, RateLimit rateLimit) throws Throwable {
        String keySuffix;
        //频率限流(基于令牌桶算法+lua脚本实现)
        Long userId = UserContext.getUserId();
        if (userId != null) {
            keySuffix = "uid:" + userId;
        } else {
            ServletRequestAttributes requestAttributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (requestAttributes != null) {
                HttpServletRequest request = requestAttributes.getRequest();
                keySuffix = "ip:" + IpUtils.getIpAddr(request);
            } else {
                keySuffix = "unknown";
            }
        }

        String businessKey = "";
        String rawContent = "";

        EvaluationContext context = new StandardEvaluationContext();
        if (StringUtils.hasText(rateLimit.key()) || StringUtils.hasText(rateLimit.contentSpEL())) {
            MethodSignature methodSignature = (MethodSignature) joinPoint.getSignature();
            Method method = methodSignature.getMethod();
            Object[] args = joinPoint.getArgs();//参数值
            String[] parameterNames = nameDiscoverer.getParameterNames(method);//参数名


            if (parameterNames != null) {
                for (int i = 0; i < parameterNames.length; i++) {
                    context.setVariable(parameterNames[i], args[i]);
                }
            }

            try {
                Expression expression;
                if (StringUtils.hasText(rateLimit.key())) {
                    expression = parser.parseExpression(rateLimit.key(), templateParserContext);
                    businessKey = expression.getValue(context, String.class) + ":";
                }

                if (StringUtils.hasText(rateLimit.contentSpEL())) {
                    expression = parser.parseExpression(rateLimit.contentSpEL());
                    rawContent = expression.getValue(context, String.class);
                }

            } catch (ParseException e) {
                log.warn("RateLimit SpEL解析失败: {}", rateLimit.key());
            }
        }

        //内容限流
        if (rateLimit.checkDuplicate() && StringUtils.hasText(rateLimit.contentSpEL())) {
            if (StringUtils.hasText(rawContent)) {
                // 2. 甚至可以去个空格，防止 "Good" 和 "Good " 绕过
                String safeContent = rawContent.trim();

                // 3. 计算 MD5
                String contentHash = Md5Util.md5(safeContent);

                // 4. 拼 Redis Key
                // 前缀 : 业务 : 用户 : 特征
                String repeatKey = "repeat:" + businessKey + keySuffix + ":hash:" + contentHash;

                // 5. 核心判断：SETNX
                // 尝试设置 key，如果 key 不存在则设置成功并返回 true，如果存在则返回 false
                Boolean isSuccess = stringRedisTemplate.opsForValue()
                        .setIfAbsent(repeatKey, "1", rateLimit.time(), TimeUnit.SECONDS);

                if (isSuccess != null && !isSuccess) {
                    throw new BusinessException(BusinessCode.CONTENT_REPEAT, "请勿重复发送相同的内容！");
                }
            }
        }


        if (StringUtils.hasText(rateLimit.key())) {
            String redisKey = "rate:" + businessKey + keySuffix;
            Long count = stringRedisTemplate.opsForValue().increment(redisKey);
            if (count != null && count == 1) {
                stringRedisTemplate.expire(redisKey, rateLimit.time(), TimeUnit.SECONDS);
            }

            if (count != null && count > rateLimit.count()) {
                throw new BusinessException(BusinessCode.OPERATION_TOO_FREQUENT);
            }
        }
        return joinPoint.proceed();
    }
}
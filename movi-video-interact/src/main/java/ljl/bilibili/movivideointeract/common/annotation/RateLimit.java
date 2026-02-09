package ljl.bilibili.movivideointeract.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimit {

    /**
     * 动态参数表达式 (SpEL)
     * 比如："#request.videoId", "#userId"
     * 如果为空，则不进行动态拼接，仅使用 key + userId 限流
     */
    String key() default "";

    int time() default 60;//限流窗口
    int count() default 5;//限流计数

    // 🌟 新增：是否开启内容防重
    boolean checkDuplicate() default false;

    // 🌟 新增：内容的 SpEL 表达式 (比如 "#request.content")
    String contentSpEL() default "";
}

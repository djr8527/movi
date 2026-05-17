package ljl.bilibili.handler;
import ljl.bilibili.enums.ResultCode;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.exception.SystemException;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import javax.servlet.http.HttpServletResponse;
import java.util.Objects;

/**
 *全局异常处理器，通过读配置文件属性决定是否启用该处理器避免网关服务webflux与mvc冲突导致捕获异常时无法追踪异常位置问题
 */
@RestControllerAdvice
@Slf4j
@ConditionalOnProperty(name = "global-exception-handler.enabled", havingValue = "true", matchIfMissing = true)
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public Result<String> handleBusinessException(BusinessException e, HttpServletResponse httpServletResponse) {
        log.warn("业务异常,code={},msg={}",e.getErrorCode(),e.getMessage());
        return Result.error(e.getErrorCode(), e.getMessage());
    }


    @ExceptionHandler(SystemException.class)
    public Result<String> handleSystemException(SystemException e, HttpServletResponse httpServletResponse) {
        log.error("系统异常,code={},msg={}",e.getErrorCode(),e.getMessage(),e);
        return Result.error(e.getErrorCode(),e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public Result<String> exceptionHandler(Exception exception, HttpServletResponse httpServletResponse) {
        //获取绑定异常的结果
        httpServletResponse.setStatus(600);
        exception.printStackTrace();
        log.error("", exception);
        return Result.error("寄了," + exception.getMessage());
    }

    /**
     * 专门拦截 @NotNull, @NotBlank 等校验失败的异常
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<Void> handleValidException(MethodArgumentNotValidException e) {

        // 2. 从异常里提取所有的错误（可能有多个字段没填）
        // 我们通常只取第一个错误提示给前端
        String defaultMessage = Objects.requireNonNull(e.getBindingResult().getFieldError()).getDefaultMessage();

        log.warn("参数校验失败: {}", defaultMessage);
        // 3. 返回统一的 Result，状态码可以是 400 或者你自定义的错误码
        // 建议：HTTP状态码返 200，业务码返 400 或特定值
        return Result.error(ResultCode.PARAM_ERROR, defaultMessage);
    }
}
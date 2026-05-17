package ljl.bilibili.exception;

import ljl.bilibili.enums.IResultCode;
import lombok.Getter;

import static ljl.bilibili.enums.ResultCode.SYSTEM_ERROR;

/**
 * 系统异常类
 */
@Getter
public class SystemException extends RuntimeException{
    private final Integer errorCode;

    /**
     * @param resultCode 状态码枚举类
     * @param cause 错误现场
     */
    public SystemException(IResultCode resultCode,Throwable cause){
        super(resultCode.getMsg(),cause);
        this.errorCode = resultCode.getCode();
    }

    /**
     * @param resultCode 状态码枚举类
     */
    public SystemException(IResultCode resultCode) {
        super(resultCode.getMsg());
        this.errorCode = SYSTEM_ERROR.getCode();
    }

    /**
     * @param resultCode 状态码枚举类
     * @param msg 自定义消息
     */
    public SystemException(IResultCode resultCode,String msg) {
        super(msg);
        this.errorCode = SYSTEM_ERROR.getCode();
    }

    /**
     * @param resultCode 状态码枚举类
     * @param msg 自定义消息
     */
    public SystemException(IResultCode resultCode,String msg,Throwable cause) {
        super(msg,cause);
        this.errorCode = SYSTEM_ERROR.getCode();
    }

    /**
     * @param msg 自定义消息
     * @param cause 案发现场
     */
    public SystemException(String msg, Throwable cause) {
        super(msg, cause);
        this.errorCode = SYSTEM_ERROR.getCode();
    }
}

package ljl.bilibili.exception;

import ljl.bilibili.enums.BusinessCode;
import ljl.bilibili.enums.IResultCode;
import lombok.Getter;



/**
 * 业务异常类
 */
@Getter
public class BusinessException extends RuntimeException{
    private final Integer errorCode;

    /**
     * @param resultCode 状态码枚举
     */
    public BusinessException(IResultCode resultCode){
        super(resultCode.getMsg());
        this.errorCode = resultCode.getCode();
    }

    /**
     * @param resultCode 状态码枚举
     * @param customMsg 自定义提示信息
     */
    public BusinessException(IResultCode resultCode, String customMsg) {
        super(customMsg); // 使用自定义的消息
        this.errorCode = resultCode.getCode();
    }
}

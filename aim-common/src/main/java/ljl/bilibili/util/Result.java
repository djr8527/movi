package ljl.bilibili.util;

import ljl.bilibili.enums.IResultCode;
import ljl.bilibili.enums.ResultCode;
import lombok.Data;
import org.apache.http.HttpStatus;
/**
 *统一响应体
 */
@Data
public class Result<T> {

    private static final int SUCCESS_CODE = HttpStatus.SC_OK;
    private static final int ERROR_CODE = 600;
    private static final int FAILED_CODE = 600;

    private int code;
    private String msg;
    private T data;

    public Result() {}

    public Result(int code, String msg, T data) {
        this.code = code;
        this.msg = msg;
        this.data = data;
    }

    // 成功响应
    private static <T> Result<T> success(String msg, T data) {
        return new Result<>(SUCCESS_CODE, msg, data);
    }
    public static <T> Result<T> success(String msg) {
        return success(msg, null);
    }

    public static <T> Result<T> success(T data) {
        return success("操作成功",data);
    }
    public static <T> Result<T> success() {
        return success("操作成功");
    }
    public static <T> Result<T> data(T data) {
        return success("查询成功", data);
    }

    // 失败响应
    public static <T> Result<T> error(String msg) {
        return new Result<>(9999, msg, null);
    }

    /**
     * @param resultCode 响应状态码枚举类
     * @return
     * @param <T>
     */
    public static <T> Result<T> error(IResultCode resultCode){
        return new Result<>(resultCode.getCode(), resultCode.getMsg(), null);
    }

    /**
     * @param resultCode 响应状态码枚举类
     * @param msg 自定义消息
     */
    public static <T> Result<T> error(IResultCode resultCode,String msg){
        return new Result<>(resultCode.getCode(), msg, null);
    }

    /**
     * @param code 自定义响应码
     * @param msg 自定义消息
     */
    public static <T> Result<T> error(Integer code,String msg){
        return new Result<>(code, msg, null);
    }


}

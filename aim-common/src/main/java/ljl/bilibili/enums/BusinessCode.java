package ljl.bilibili.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum BusinessCode implements IResultCode{
    // 用户模块错误码1xxx，返回 1000~1999
    NOT_LOGIN(1000,"用户未登录"),

    COMMENT_NOT_EXIST(2000,"评论不存在"),
    NO_PERMISSION(2001,"无权限"),
    METADATA_ERROR(2002,"元数据有误"),
    OPERATION_TOO_FREQUENT(2003,"操作频繁，请稍后尝试"),
    CONTENT_REPEAT(2004,"内容重复"),

    DEFAULT_NOT_ALLOW_DELETE(3001,"默认收藏夹不允许被删除"),
    FOLDER_NOT_EMPTY(3002,"收藏夹不为空"),
    FOLDER_NOT_FOUND(3003,"收藏夹未找到"),
    FOLDER_ALREADY_DELETED(3004,"收藏夹已经被删除，操作不合法"),
    FAVORITE_RECORD_NOT_EXIST(3005,"收藏视频不存在"),
    VIDEO_INVALID(3006,"收藏视频已失效"),

    VIDEO_NOT_FOUND(4001, "视频不存在"),
    NO_AUTH(4002,"无权限访问"),


    // minio模块错误码5xxx，返回5000~5999
    BUCKET_NOT_EXIST(5001, "存储桶不存在"),
    FILE_NOT_FOUND(5002, "文件不存在"),
    FILE_TOO_LARGE(5003, "文件过大"),
    FILE_TOO_SMALL(5004, "文件过小"),
    TASK_NOT_FOUND(5005,"上传任务不存在"),
    META_NOT_FOUND(5006,"物理记录不存在"),
    CONTENT_TYPE_NOT_ALLOWED(5007,"不支持的文件类型");

    private final Integer code;
    private final String msg;
}

package ljl.bilibili.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum SystemCode implements IResultCode {

    REBUILD_REDIS_ID_CNT_FAIL(400001,"重建redis粉丝数量/关注数量失败"),

    MINIO_CONNECT_TIMEOUT(50001, "minio连接超时"),
    MINIO_CONNECT_FAIL(50002,"minio连接失败"),
    MINIO_SYSTEM_ERROR(59999, "minio服务异常"),
    MINIO_META_DATA_MISSED(50003,"minio元数据缺失"),

    DB_INSERT_FAIL(60000,"数据库插入失败"),
    DB_UPDATE_FAIL(60001,"数据库更新失败"),

    CREATE_TEMP_FOLDER_FAIL(70000,"创建临时目录失败"),
    CREATE_FILE_FAIL(70001,"文件下载或写入本地失败"),
    TRANSCODE_FAIL(70002,"转码命令执行失败"),
    TRANSCODE_UPLOAD_FAIL(70003,"转码上传失败");

    private final Integer code;
    private final String msg;
}
package ljl.bilibili.video.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 针对file_upload_task的status字段的枚举类
 */
@Getter
@AllArgsConstructor
public enum MultiPartUploadTaskStatus implements BaseEnum {
    INIT(0,"分片初始化"),
    UPLOADING(1,"分片上传中"),
    MERGING(2,"分片合并中"),
    SUCCESS(3,"分片上传成功"),
    FAIL(4,"分片上传失败");

    @EnumValue//存mysql时的值
    @JsonValue//返回前端Json时的值
    private final Integer code;
    private final String desc;
}

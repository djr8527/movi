package ljl.bilibili.enums.status;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 针对file_meta的transcoding_status字段的枚举类
 */
@Getter
@AllArgsConstructor
public enum TranscodeStatus implements BaseEnum {
    INIT(0,"转码任务初始化"),
    PROCESSING(1,"转码中"),
    SUCCESS(2,"转码成功"),
    FAIL(3,"转码失败"),
    PROCESSING_BIGFILE(4,"大文件转码"),
    WAITING_BIGFILE(5,"大文件等待被处理");

    @EnumValue
    @JsonValue
    private final Integer code;
    private final String desc;
}

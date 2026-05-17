package ljl.bilibili.video.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 针对file_meta的is_uploaded字段的枚举类
 */
@Getter
@AllArgsConstructor
public enum FileMetaExistStatus implements BaseEnum {
    NOT_EXISTED(0,"物理存储不存在(上传中)"),
    EXISTED(1,"物理存储存在(可秒传)");

    @EnumValue//存mysql时的值
    @JsonValue//返回前端Json时的值
    private final Integer code;
    private final String desc;
}

package ljl.bilibili.video.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;


/**
 * 针对file_meta的delete_flag字段的枚举类
 */
@Getter
@AllArgsConstructor
public enum FileMetaDeleteStatus implements BaseEnum {
    NOT_DELETED(0,"物理存储未删除"),
    DELETED(1,"物理存储已删除");

    @EnumValue//存mysql时的值
    @JsonValue//返回前端Json时的值
    private final Integer code;
    private final String desc;
}

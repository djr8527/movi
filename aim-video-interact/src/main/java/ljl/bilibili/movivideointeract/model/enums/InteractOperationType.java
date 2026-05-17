package ljl.bilibili.movivideointeract.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum InteractOperationType implements BaseEnum {
    OPERATION_LIKE(0,"like"),
    OPERATION_COMMENT(1,"comment"),
    OPERATION_COLLECT(2,"collect"),
    OPERATION_PLAY(3,"play"),
    OPERATION_DANMAKU(4,"danmaku");

    @JsonValue
    @EnumValue
    private final Integer code;
    private final String desc;

    public static InteractOperationType getTypeByDesc(String desc){
        if (desc == null || desc.trim().isEmpty()) {
            return null;
        }
        for (InteractOperationType type : InteractOperationType.values()) {
            if (desc.equals(type.getDesc())) {
                return type;
            }
        }
        return null;
    }
}

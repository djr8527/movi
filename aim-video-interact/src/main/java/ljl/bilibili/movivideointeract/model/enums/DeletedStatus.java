package ljl.bilibili.movivideointeract.model.enums;

import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum DeletedStatus implements BaseEnum {
    DELETED(1,"已删除"),
    NOT_DELETED(0,"未删除");

    private final Integer code;
    private final String desc;
}

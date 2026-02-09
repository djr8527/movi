package ljl.bilibili.movivideointeract.model.enums;

import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

@AllArgsConstructor
@Getter
public enum LikeOpType implements BaseEnum {
    OP_LIKE(1,"like operation"),
    OP_UNLIKE(0,"unlike_operation");


    private final Integer code;
    private final String desc;
}

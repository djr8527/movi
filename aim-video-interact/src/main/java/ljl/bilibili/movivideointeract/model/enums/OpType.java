package ljl.bilibili.movivideointeract.model.enums;

import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

@AllArgsConstructor
@Getter
public enum OpType implements BaseEnum {
    OP_EXECUTION(1,"Action Execution"),
    OP_CANCEL(0,"Action Cancellation");


    private final Integer code;
    private final String desc;
}

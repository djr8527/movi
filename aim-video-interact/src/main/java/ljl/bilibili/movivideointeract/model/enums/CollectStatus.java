package ljl.bilibili.movivideointeract.model.enums;

import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum CollectStatus implements BaseEnum {
    COLLECTED(1,"收藏"),
    NOT_COLLECTED(0,"取消收藏");

    private final Integer code;
    private final String desc;
}

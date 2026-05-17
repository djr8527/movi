package ljl.bilibili.movivideointeract.model.enums;

import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum FavoriteFolderVisibility implements BaseEnum {

    PUBLIC(1,"公开展示"),
    PRIVATE(0,"仅自己可见");

    private final Integer code;
    private final String desc;
}

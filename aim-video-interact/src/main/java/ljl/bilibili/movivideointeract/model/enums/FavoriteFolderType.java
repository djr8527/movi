package ljl.bilibili.movivideointeract.model.enums;

import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

@AllArgsConstructor
@Getter
public enum FavoriteFolderType implements BaseEnum {
    DEFAULT(1,"默认收藏夹"),
    CUSTOM(0,"自定义收藏夹");
    private final Integer code;
    private final String desc;
}

package ljl.bilibili.movivideointeract.model.enums;

import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum VideoFavoriteStatus implements BaseEnum {
    VALID(1, "视频记录有效"),
    INVALID(0, "视频记录失效");


    private final Integer code;
    private final String desc;
}

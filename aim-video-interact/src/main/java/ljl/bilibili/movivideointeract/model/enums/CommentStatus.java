package ljl.bilibili.movivideointeract.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum CommentStatus implements BaseEnum {
    UNDER_REVIEW(0,"under review"),
    NORMAL(1,"normal"),
    LOGIC_DELETE(-1,"logic delete"),
    ILLEGAL(-2,"illegal"),
    ADMIN_DELETE(-3,"admin delete");

    @JsonValue
    @EnumValue
    private final Integer code;
    private final String desc;

}

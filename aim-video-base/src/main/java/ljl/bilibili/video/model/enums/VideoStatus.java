package ljl.bilibili.video.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum VideoStatus {
    PENDING_REVIEW(0, "待审核"),
    PUBLISHED(1, "已上架"),
    REJECTED(-1, "审核不通过"),
    TAKEN_DOWN(-2, "管理员下架");

    @JsonValue
    @EnumValue
    private final Integer code;
    private final String desc;
}

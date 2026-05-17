package ljl.bilibili.movivideointeract.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import ljl.bilibili.enums.BaseEnum;
import ljl.bilibili.movivideointeract.util.RedisKeyUtils;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;

@Getter
@AllArgsConstructor
public enum BizContentType implements BaseEnum {
    BIZ_COMMENT(0,"biz_comment"),
    BIZ_VIDEO(1,"biz_video"),
    BIZ_USER(2,"biz_user"),
    BIZ_DYNAMIC(3,"biz_dynamic");

    @JsonValue
    @EnumValue
    private final Integer code;
    private final String desc;

    public static BizContentType getTypeByDesc(String desc){
        if (desc == null || desc.trim().isEmpty()) {
            return null;
        }
        for (BizContentType type : BizContentType.values()) {
            if (desc.equals(type.getDesc())) {
                return type;
            }
        }
        return null;
    }

    public static List<String> getDirtyKeys(){
        List<String> keys = new ArrayList<>();
        for (BizContentType bizType : BizContentType.values()) {
            keys.add(RedisKeyUtils.getKeyStatsDirty(bizType));
        }
        return keys;
    }

    public static BizContentType of(Integer code){
        if (code == null) {
            return null;
        }

        for (BizContentType type : BizContentType.values()) {
            if (code.equals(type.getCode())) {
                return type;
            }
        }

        return null;
    }
}

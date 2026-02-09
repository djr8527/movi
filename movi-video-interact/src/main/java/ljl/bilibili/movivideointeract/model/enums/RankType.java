package ljl.bilibili.movivideointeract.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum RankType implements BaseEnum {
    LATEST(0,"rank latest"),
    HOT(1,"rank hot");

    @JsonValue
    @EnumValue
    private final Integer code;
    private final String desc;


    public static RankType of(Integer code){
        for (RankType type : RankType.values()) {
            if(code.equals(type.getCode())){
                return type;
            }
        }

        return HOT;
    }
}

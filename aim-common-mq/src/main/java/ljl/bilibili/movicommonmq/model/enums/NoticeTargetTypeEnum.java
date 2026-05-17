package ljl.bilibili.movicommonmq.model.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum NoticeTargetTypeEnum {
    VIDEO(1,"视频"),
    COMMENT(2,"评论"),
    UNKNOWN(-1,"未知");

    private final Integer code;
    private final String desc;

    public static NoticeTargetTypeEnum getByCode(Integer code){
        if (code == null) { // <--- 这一行是大厂代码 Review 的必查点
            return null;
        }
        for (NoticeTargetTypeEnum value : NoticeTargetTypeEnum.values()) {
            if(value.getCode().equals(code)){
                return value;
            }
        }
        return null;
    }
}

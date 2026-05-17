package ljl.bilibili.notice.model.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum NoticeReadStatusEnum {
    UNREAD(0,"未读"),
    READ_ALREADY(1,"已读");

    private final Integer code;
    private final String desc;

    public static NoticeReadStatusEnum getByCode(Integer code){
        if(code==null){
            return null;
        }

        for (NoticeReadStatusEnum value : NoticeReadStatusEnum.values()) {
            if(value.code.equals(code)){
                return value;
            }
        }
        return null;
    }
}

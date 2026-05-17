package ljl.bilibili.movicommonmq.model.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum NoticeTypeEnum{
    LIKE(1,"点赞"),
    COMMENT(2,"评论"),
    COLLECT(3,"收藏"),
    SYSTEM(4,"系统");

    private final Integer code;
    private final String desc;

    public static NoticeTypeEnum getByCode(Integer code){
        if (code == null) { // <--- 这一行是大厂代码 Review 的必查点
            return null;
        }
        for (NoticeTypeEnum value : NoticeTypeEnum.values()) {
            if(value.getCode().equals(code)){
                return value;
            }
        }
        return null;
    }
}

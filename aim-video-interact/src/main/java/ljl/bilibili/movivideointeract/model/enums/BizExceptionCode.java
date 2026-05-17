package ljl.bilibili.movivideointeract.model.enums;

import ljl.bilibili.enums.IResultCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum BizExceptionCode implements IResultCode {
    CANNOT_FIND_AUTHOR(70001,"无法找到作者信息"),
    MQ_SEND_ERROR(70002,"MQ send error" ),
    MISSING_BIZ_TYPE(70003,"缺失业务类型信息");



    private final Integer code;
    private final String msg;
}

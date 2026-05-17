package ljl.bilibili.movivideointeract.model.request.like;

import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import lombok.Data;

@Data
public class LikeSingletonRequest {
    private Long bizId;
    private BizContentType bizType;//前端直接传枚举名
}

package ljl.bilibili.notice.model.response;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class NoticeListResponse {
    private Long id;
    private Integer type;
    private List<Long> senderIds;
    private Integer senderCount;
    private Long targetId;
    private Integer targetType;
    private String extra;
    private Integer status;
    private LocalDateTime createTime;
}

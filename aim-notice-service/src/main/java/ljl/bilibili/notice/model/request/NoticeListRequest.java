package ljl.bilibili.notice.model.request;

import lombok.Data;

@Data
public class NoticeListRequest {
    /**
     * 1-点赞 2-回复 3-收藏 4-系统
     */
    private Integer type;
    private Integer page = 1;
    private Integer size = 20;
}

package ljl.bilibili.notice.model.request;

import lombok.Data;

@Data
public class ReadAllRequest {
    /**
     * 1-点赞 2-回复 3-收藏 4-系统
     */
    private Integer type;
}

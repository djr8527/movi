package ljl.bilibili.notice.model.response;

import ljl.bilibili.movicommonmq.model.enums.NoticeTypeEnum;
import lombok.Data;

@Data
public class NoticeUnReadCountResponse {
    private Integer likeCount;
    private Integer commentCount;
    private Integer collectCount;
    private Integer systemCount;
    private Integer totalCount;

    public void setByType(Integer count, NoticeTypeEnum type) {
        switch (type) {
            case LIKE:
                this.likeCount = count;
                break;
            case COMMENT:
                this.commentCount = count;
                break;
            case COLLECT:
                this.collectCount = count;
                break;
            case SYSTEM:
                this.systemCount = count;
                break;
        }
    }
}

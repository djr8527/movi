package ljl.bilibili.movicommonmq.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import ljl.bilibili.movicommonmq.model.enums.NoticeTargetTypeEnum;
import ljl.bilibili.movicommonmq.model.enums.NoticeTypeEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NoticeMessage {
    private Integer type;       // 1-点赞 2-回复 3-收藏 4-系统（发生了什么）
    private Long senderId;      // 发送者id（系统通知为0）
    private Long receiverId;    // 接收者id
    private Long targetId;      // 目标id
    private Integer targetType; // 目标类型 1-视频 2-评论 （发生的主体是什么）
    private String extra;       // json扩展字段
    private Long timestamp;     // 事件发生时间戳

    @JsonIgnore
    public void setNoticeType(NoticeTypeEnum type) {
        this.type = type.getCode();
    }

    @JsonIgnore
    public NoticeTypeEnum getNoticeType(){
        return NoticeTypeEnum.getByCode(this.type);
    }

    @JsonIgnore
    public void setNoticeTargetType(NoticeTargetTypeEnum targetType) {
        this.targetType = targetType.getCode();
    }

    @JsonIgnore
    public NoticeTargetTypeEnum getNoticeTargetType(){
        return NoticeTargetTypeEnum.getByCode(this.targetType);
    }
}

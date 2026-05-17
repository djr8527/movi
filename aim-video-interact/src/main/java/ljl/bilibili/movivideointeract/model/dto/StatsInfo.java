package ljl.bilibili.movivideointeract.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class StatsInfo {
    // 视频/评论共用
    private Long likeCount;
    private Long commentCount;
    // 视频独有
    private Long collectCount;
    private Long playCount;
    private Long danmakuCount;

    // 1. 定义一个 Map，Key是字段名，Value是“怎么设置这个字段的动作”
    private static final Map<String, BiConsumer<StatsInfo, Long>> SETTER_MAP = new HashMap<>();

    static {
        // 这里的引用非常清晰
        SETTER_MAP.put(InteractOperationType.OPERATION_LIKE.getDesc(), StatsInfo::setLikeCount);
        SETTER_MAP.put(InteractOperationType.OPERATION_COLLECT.getDesc(), StatsInfo::setCollectCount);
        SETTER_MAP.put(InteractOperationType.OPERATION_COMMENT.getDesc(), StatsInfo::setCommentCount);
        SETTER_MAP.put(InteractOperationType.OPERATION_PLAY.getDesc(), StatsInfo::setPlayCount);
        SETTER_MAP.put(InteractOperationType.OPERATION_DANMAKU.getDesc(), StatsInfo::setDanmakuCount);
    }

    // 2. 方法体会变得极其简洁
    public void setStatsInfoByField(String field, Long data) {
        BiConsumer<StatsInfo, Long> setter = SETTER_MAP.get(field);
        if (setter != null) {
            setter.accept(this, data); // 执行 setter 方法
        }
    }

    /**
     * 将对象转为 Map 结构，方便循环处理（如回写 Redis）
     */
    public Map<String, Long> getSnapshot() {
        Map<String, Long> map = new HashMap<>();
        if (likeCount != null) map.put(InteractOperationType.OPERATION_LIKE.getDesc(), likeCount);
        if (commentCount != null) map.put(InteractOperationType.OPERATION_COMMENT.getDesc(), commentCount);
        if (collectCount != null) map.put(InteractOperationType.OPERATION_COLLECT.getDesc(), collectCount);
        if (playCount != null) map.put(InteractOperationType.OPERATION_PLAY.getDesc(), playCount);
        if (danmakuCount != null) map.put(InteractOperationType.OPERATION_DANMAKU.getDesc(), danmakuCount);
        return map;
    }
}

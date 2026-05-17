package ljl.bilibili.movivideointeract.model.message;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 历史记录删除消息体
 * 兼容：单条删除、批量删除、清空全部
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HistoryDelMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 用户ID (必填)
     * 确定是谁的操作
     */
    private Long userId;

    /**
     * 要删除的视频ID列表
     * 1. 单条删除：List 中放 1 个 ID
     * 2. 批量删除：List 中放 N 个 ID
     * 3. 清空全部：此字段可为 null 或空，忽略不看
     */
    private List<Long> videoIds;

    /**
     * 是否清空该用户所有历史
     * true: 忽略 videoIds，直接逻辑删除该 userId 下所有数据
     * false: 仅删除 videoIds 列表中的数据
     */
    private Boolean isClearAll;

    /**
     * 操作时间戳
     * 用于记录删除时间 (update_time) 或者解决乱序逻辑
     */
    private Long operationTime;
}

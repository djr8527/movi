package ljl.bilibili.movivideointeract.model.message;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Builder
@AllArgsConstructor
@NoArgsConstructor
@Data
public class HistoryMessage {
    private Long id;
    private Long userId;

    private Long videoId;

    private Integer progress;
    private Long viewTime;//观看时间
}

package ljl.bilibili.movivideointeract.model.request.like;

import lombok.Data;

import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.util.List;

@Data
public class LikeBatchQueryRequest {
    /**
     * 业务类型 (1-视频, 2-评论)
     * 放在外层，避免每个 ID 都传一遍，减少 JSON 体积
     */
    @NotNull(message = "业务类型不能为空")
    private Integer bizType;

    /**
     * 业务ID列表
     * 限制单次查询数量（例如最多 50 个），防止 SQL IN 过长
     */
    @NotEmpty(message = "ID列表不能为空")
    @Size(max = 50, message = "单次查询不能超过50条")
    private List<Long> bizIds;
}

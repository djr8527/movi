package ljl.bilibili.movivideointeract.model.response.like;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.Map;

/**
 * 响应对象
 * 建议使用 Map<String, ...>，将 Long 转为 String 作为 Key
 */
@Data
@AllArgsConstructor
public class LikeBatchQueryResponse {
    // Key: bizId (转成 String 防止 JS 精度丢失)
    // Value: 点赞详情
    private Map<Long, LikeInfoResponse> result;

}

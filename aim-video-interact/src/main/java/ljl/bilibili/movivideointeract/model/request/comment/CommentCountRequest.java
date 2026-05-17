package ljl.bilibili.movivideointeract.model.request.comment;

import io.swagger.annotations.ApiModel;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import lombok.Data;

import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;
import java.util.List;

@Data
@ApiModel("评论计数请求")
public class CommentCountRequest {
    /**
     * 业务对象类型
     * VIDEO = 查询视频的总评论数
     * COMMENT = 查询根评论的子回复数
     */
    @NotNull
    private Integer bizType;

    /**
     * 需要查询的 ID 列表
     * 如果 bizType=VIDEO，这里传 [videoId]
     * 如果 bizType=COMMENT，这里传 [commentId1, commentId2...]
     */
    @NotEmpty
    private List<Long> targetIds;
}

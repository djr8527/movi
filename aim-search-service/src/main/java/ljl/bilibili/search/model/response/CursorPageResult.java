package ljl.bilibili.search.model.response;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.util.Collections;
import java.util.List;

@Data
public class CursorPageResult<T> {

    @ApiModelProperty("数据列表")
    private List<T> list;

    @ApiModelProperty("下一页游标，null 表示没有更多")
    private String nextCursor;

    @ApiModelProperty("是否还有更多")
    private Boolean hasMore;

    public static <T> CursorPageResult<T> of(List<T> list, String nextCursor, boolean hasMore) {
        CursorPageResult<T> result = new CursorPageResult<>();
        result.setList(list);
        result.setNextCursor(nextCursor);
        result.setHasMore(hasMore);
        return result;
    }

    public static <T> CursorPageResult<T> empty() {
        return of(Collections.emptyList(), null, false);
    }
}

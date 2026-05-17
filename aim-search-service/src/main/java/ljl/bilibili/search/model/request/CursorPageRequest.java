package ljl.bilibili.search.model.request;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

@Data
public class CursorPageRequest {

    @ApiModelProperty("游标值，首次请求传 null")
    private String cursor;

    @ApiModelProperty("每页条数，默认 20")
    private Integer size = 20;
}

package ljl.bilibili.search.model.request;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

@Data
public class UserSearchRequest {

    @ApiModelProperty("搜索关键词")
    private String keyword;

    @ApiModelProperty("排序方式：RELEVANCE / FANS_DESC / FANS_ASC，默认 RELEVANCE")
    private String sortType;

    @ApiModelProperty("页码，从 1 开始")
    private Integer page = 1;

    @ApiModelProperty("每页条数")
    private Integer size = 20;

}

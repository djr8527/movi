package ljl.bilibili.search.model.request;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

@Data
public class VideoSearchRequest {

    @ApiModelProperty("搜索关键词（按作者浏览时可不传）")
    private String keyword;

    @ApiModelProperty("作者 UID，用于查询指定用户的投稿列表")
    private String authorUid;

    @ApiModelProperty("排序方式：HOTTEST / NEWEST，默认 HOTTEST")
    private String sortType;

    @ApiModelProperty("时间范围：ALL / DAY / WEEK / MONTH / HALF_YEAR，默认 ALL")
    private String timeRange;

    @ApiModelProperty("页码，从 1 开始")
    private Integer page = 1;

    @ApiModelProperty("每页条数")
    private Integer size = 20;
}

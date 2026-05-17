package ljl.bilibili.video.model.request;

import lombok.Data;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;

@Data
public class QueryVideoSubmissionsRequest {
    @Min(1)
    private Integer pageNo = 1;
    @Min(1)
    @Max(50)
    private Integer pageSize = 10;
}

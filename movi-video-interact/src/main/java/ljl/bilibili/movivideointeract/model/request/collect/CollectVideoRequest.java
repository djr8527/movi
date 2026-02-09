package ljl.bilibili.movivideointeract.model.request.collect;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.Min;
import javax.validation.constraints.NotEmpty;
import java.util.List;

/**
 * 收藏视频请求
 */
@Data
@ApiModel(description = "收藏视频请求")
public class CollectVideoRequest {

    @ApiModelProperty(value = "收藏夹ID集合,全量收藏夹集合", required = true)
    private List<Long> folderIds;
}






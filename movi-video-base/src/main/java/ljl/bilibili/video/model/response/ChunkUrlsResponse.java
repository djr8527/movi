package ljl.bilibili.video.model.response;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@AllArgsConstructor
@NoArgsConstructor
@ApiModel("分片上传url响应")
public class ChunkUrlsResponse {
    @ApiModelProperty("分片url响应map")
    Map<Integer,String> urlsMap;
}

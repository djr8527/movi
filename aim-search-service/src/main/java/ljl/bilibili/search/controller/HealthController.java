package ljl.bilibili.search.controller;

import ljl.bilibili.search.constant.EsIndexConstant;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.elasticsearch.action.admin.cluster.health.ClusterHealthRequest;
import org.elasticsearch.action.admin.cluster.health.ClusterHealthResponse;
import org.elasticsearch.client.RequestOptions;
import org.elasticsearch.client.RestHighLevelClient;
import org.elasticsearch.client.core.CountRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/health")
@Slf4j
public class HealthController {

    @Resource
    private RestHighLevelClient client;

    @GetMapping("/es")
    public Result<Map<String, Object>> esHealth() {
        Map<String, Object> info = new HashMap<>();
        try {
            ClusterHealthResponse health = client.cluster()
                    .health(new ClusterHealthRequest(), RequestOptions.DEFAULT);
            info.put("status", health.getStatus().name().toLowerCase());
            info.put("numberOfNodes", health.getNumberOfNodes());
            info.put("activeShards", health.getActiveShards());

            long videoCount = client.count(new CountRequest(EsIndexConstant.VIDEO_INDEX), RequestOptions.DEFAULT).getCount();
            long userCount = client.count(new CountRequest(EsIndexConstant.USER_INDEX), RequestOptions.DEFAULT).getCount();
            info.put("videoDocCount", videoCount);
            info.put("userDocCount", userCount);

            return Result.data(info);
        } catch (Exception e) {
            log.error("ES 健康检查失败", e);
            info.put("status", "unreachable");
            info.put("error", e.getMessage());
            return Result.data(info);
        }
    }
}

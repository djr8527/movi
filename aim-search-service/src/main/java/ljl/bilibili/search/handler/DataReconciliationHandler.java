package ljl.bilibili.search.handler;

import com.xxl.job.core.handler.annotation.XxlJob;
import ljl.bilibili.search.constant.EsIndexConstant;
import ljl.bilibili.search.mapper.UserInfoReadMapper;
import ljl.bilibili.search.mapper.VideoInfoReadMapper;
import lombok.extern.slf4j.Slf4j;
import org.elasticsearch.client.RequestOptions;
import org.elasticsearch.client.RestHighLevelClient;
import org.elasticsearch.client.core.CountRequest;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Component
@Slf4j
public class DataReconciliationHandler {

    private static final double THRESHOLD = 0.05;

    @Resource
    private VideoInfoReadMapper videoInfoReadMapper;
    @Resource
    private UserInfoReadMapper userInfoReadMapper;
    @Resource
    private RestHighLevelClient client;

    @XxlJob("dataReconciliation")
    public void dataReconciliation() {
        try {
            checkIndex("video", EsIndexConstant.VIDEO_INDEX,
                    videoInfoReadMapper.selectCount(null).longValue());
            checkIndex("user", EsIndexConstant.USER_INDEX,
                    userInfoReadMapper.selectCount(null).longValue());
        } catch (Exception e) {
            log.error("数据对账任务执行失败", e);
        }
    }

    private void checkIndex(String name, String index, long mysqlCount) {
        try {
            long esCount = client.count(new CountRequest(index), RequestOptions.DEFAULT).getCount();
            long diff = Math.abs(mysqlCount - esCount);
            double ratio = mysqlCount > 0 ? (double) diff / mysqlCount : 0;

            if (ratio > THRESHOLD) {
                log.warn("数据对账告警: {} MySQL={} ES={} 差异率={}%",
                        name, mysqlCount, esCount, String.format("%.2f", ratio * 100));
            } else {
                log.info("数据对账通过: {} MySQL={} ES={}", name, mysqlCount, esCount);
            }
        } catch (Exception e) {
            log.error("数据对账 {} ES查询失败", name, e);
        }
    }
}

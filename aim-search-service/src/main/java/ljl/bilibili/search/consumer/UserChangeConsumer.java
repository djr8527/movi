package ljl.bilibili.search.consumer;

import cn.hutool.core.lang.TypeReference;
import cn.hutool.json.JSONUtil;
import ljl.bilibili.enums.CanalAction;
import ljl.bilibili.model.dto.CanalBean;
import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.search.constant.SearchMqConstant;
import ljl.bilibili.search.doc.UserDoc;
import ljl.bilibili.search.repository.UserEsRepository;
import ljl.bilibili.search.repository.VideoEsRepository;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.elasticsearch.ElasticsearchStatusException;
import org.elasticsearch.rest.RestStatus;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.io.IOException;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RocketMQMessageListener(
        topic = SearchMqConstant.ROCKETMQ_TOPIC_USER_INFO_CHANGE,
        consumerGroup = SearchMqConstant.ROCKETMQ_CONSUMER_GROUP_CANAL_USER_INFO
)
public class UserChangeConsumer extends MqConsumerTemplate<String> {

    @Resource
    private UserEsRepository userEsRepository;
    @Resource
    private VideoEsRepository videoEsRepository;

    @Override
    protected void execute(String rawJson) {
        CanalBean<Map<String, String>> message = JSONUtil.toBean(rawJson,
                new TypeReference<CanalBean<Map<String, String>>>() {}, true);

        String table = message.getTable();
        String type = message.getType();

        if (!CanalAction.INSERT.name().equals(type)
                && !CanalAction.UPDATE.name().equals(type)
                && !CanalAction.DELETE.name().equals(type)) {
            return;
        }

        List<Map<String, String>> dataList = message.getData();
        if (dataList == null || dataList.isEmpty()) {
            return;
        }

        for (Map<String, String> data : dataList) {
            try {
                switch (table) {
                    case "t_user_info":
                        handleUserInfo(type, data);
                        break;
                    case "t_stats_user":
                        handleUserStat(type, data);
                        break;
                    case "t_follow":
                        handleFollow(type, data);
                        break;
                    default:
                        log.debug("UserChangeConsumer 忽略表: {}", table);
                }
            } catch (IOException e) {
                // ES 网络/IO 异常 → 抛出触发 MQ 重试
                throw new RuntimeException("ES 通信异常，触发 MQ 重试, table=" + table, e);
            } catch (ElasticsearchStatusException e) {
                if (isRetryable(e)) {
                    throw new RuntimeException("ES 集群异常，触发 MQ 重试, table=" + table, e);
                }
                log.error("ES 业务异常(不可重试)，跳过此记录, table={}, data={}", table, data, e);
            } catch (IllegalArgumentException e) {
                log.error("数据解析异常，跳过此记录, table={}, data={}", table, data, e);
            }
        }
    }

    // ==================== t_user_info ====================

    private void handleUserInfo(String type, Map<String, String> data) throws IOException {
        if (!CanalAction.INSERT.name().equals(type) && !CanalAction.UPDATE.name().equals(type)) {
            return;
        }

        UserDoc doc = new UserDoc();
        doc.setId(parseLong(data.get("user_id")));
        doc.setNickname(data.get("nick_name"));
        doc.setIntro(data.get("intro"));
        doc.setCover(data.get("avatar"));

        // INSERT 用全量 upsert，UPDATE 用部分更新
        if (CanalAction.INSERT.name().equals(type)) {
            userEsRepository.upsert(doc);
        } else {
            userEsRepository.partialUpdate(doc);
        }
        log.info("用户信息同步 ES: userId={}", doc.getId());

        // 辅助操作：更新该用户所有视频的 authorName，失败降级
        if (data.containsKey("nick_name") && doc.getId() != null) {
            try {
                videoEsRepository.updateAllByAuthor(doc.getId(), data.get("nick_name"));
            } catch (IOException e) {
                log.warn("更新视频 authorName 降级, userId={}，等待全量同步修复", doc.getId(), e);
            }
        }
    }

    // ==================== t_stats_user ====================

    private void handleUserStat(String type, Map<String, String> data) throws IOException {
        if (!CanalAction.UPDATE.name().equals(type)) {
            return;
        }

        Long userId = parseLong(data.get("user_id"));
        int videoCount = parseInt(data.get("video_count"));
        userEsRepository.updateVideoCount(userId, videoCount);
        log.info("用户统计同步 ES: userId={}, videoCount={}", userId, videoCount);
    }

    // ==================== t_follow ====================

    private void handleFollow(String type, Map<String, String> data) throws IOException {
        Long idolId = parseLong(data.get("idol_id"));

        if (CanalAction.INSERT.name().equals(type)) {
            userEsRepository.updateFansCount(idolId, 1);
            log.info("关注新增，粉丝数+1: idolId={}", idolId);
        } else if (CanalAction.DELETE.name().equals(type)) {
            userEsRepository.updateFansCount(idolId, -1);
            log.info("取关，粉丝数-1: idolId={}", idolId);
        }
    }

    // ==================== 判断 ES 异常是否可重试 ====================

    private boolean isRetryable(ElasticsearchStatusException e) {
        RestStatus status = e.status();
        return status.getStatus() >= 500 || status == RestStatus.TOO_MANY_REQUESTS;
    }

    // ==================== 工具方法 ====================

    private Long parseLong(String value) {
        if (value == null || value.isEmpty()) return null;
        return Long.parseLong(value);
    }

    private int parseInt(String value) {
        if (value == null || value.isEmpty()) return 0;
        return Integer.parseInt(value);
    }
}

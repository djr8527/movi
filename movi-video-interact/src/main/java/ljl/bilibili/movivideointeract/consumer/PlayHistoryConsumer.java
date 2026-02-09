package ljl.bilibili.movivideointeract.consumer;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.json.JSONUtil;
import ljl.bilibili.movicommonmq.service.MqBatchConsumerTemplate;
import ljl.bilibili.movivideointeract.constant.InteractConstant;
import ljl.bilibili.movivideointeract.entity.play.VideoHistory;
import ljl.bilibili.movivideointeract.model.dto.VideoInfo;
import ljl.bilibili.movivideointeract.model.message.HistoryDelMessage;
import ljl.bilibili.movivideointeract.model.message.HistoryMessage;
import ljl.bilibili.movivideointeract.service.play.PlayService;
import ljl.bilibili.movivideointeract.util.VideoInfoCache;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RocketMQMessageListener(
        topic = InteractConstant.ROCKETMQ_TOPIC_PLAY_HISTORY,
        consumerGroup = InteractConstant.ROCKETMQ_CONSUMER_GROUP_PLAY_HISTORY,
        selectorExpression = InteractConstant.ROCKETMQ_TAG_PLAY_HISTORY + " || " + InteractConstant.ROCKETMQ_TAG_DELETE_PLAY_HISTORY)
public class PlayHistoryConsumer extends MqBatchConsumerTemplate<String> {
    @Resource
    private VideoInfoCache videoInfoCache;
    @Resource
    private PlayService playService;

    /**
     * @param dataList     解析好的数据列表 (如果是 String 泛型，这里是 JSON 列表)
     * @param originalMsgs 原始消息列表 (用于获取 Tag, Keys)
     */
    @Override
    protected void executeBatch(List<String> dataList, List<MessageExt> originalMsgs) {
        List<VideoHistory> addList = new ArrayList<>();
        List<HistoryDelMessage> delList = new ArrayList<>();

        for (int i = 0; i < originalMsgs.size(); i++) {
            String tag = originalMsgs.get(i).getTags();
            String jsonBody = dataList.get(i);

            try {
                if (InteractConstant.ROCKETMQ_TAG_DELETE_PLAY_HISTORY.equals(tag)) {
                    HistoryDelMessage delMsg = JSONUtil.toBean(jsonBody, HistoryDelMessage.class);
                    delList.add(delMsg);
                } else if (InteractConstant.ROCKETMQ_TAG_PLAY_HISTORY.equals(tag)) {
                    HistoryMessage addMsg = JSONUtil.toBean(jsonBody, HistoryMessage.class);
                    VideoHistory history = new VideoHistory();
                    BeanUtil.copyProperties(addMsg, history);
                    VideoInfo videoInfo = videoInfoCache.getVideoInfo(addMsg.getVideoId());
                    if (videoInfo != null) {
                        BeanUtil.copyProperties(videoInfo, history);
                    } else {
                        history.setVideoTitle("视频信息未获取");
                    }
                    addList.add(history);
                }
            } catch (Exception e) {
                log.error("历史记录批量消费解析失败，消息id:{},jsonBody:{}", originalMsgs.get(i).getMsgId(), jsonBody, e);
            }
        }

        if (CollUtil.isNotEmpty(addList)) {
            // 内存去重
            addList = dedupInserts(addList);
            playService.batchAddHistory(addList);
        }

        if (CollUtil.isNotEmpty(delList)) {
            playService.batchDeleteHistory(delList);
        }
    }

    /**
     * 去重，videoId,userId，只保留最后1次的播放时间
     */
    private List<VideoHistory> dedupInserts(List<VideoHistory> list) {
        if (list.size() <= 1) return list;
        Map<String, VideoHistory> map = new HashMap<>();
        for (VideoHistory item : list) {
            String key = item.getUserId() + ":" + item.getVideoId();
            VideoHistory exist = map.get(key);
            if (exist == null || item.getViewTime() > exist.getViewTime()) {
                map.put(key, item);
            }
        }
        return new ArrayList<>(map.values());
    }
}

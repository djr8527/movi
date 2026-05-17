package ljl.bilibili.movivideointeract.consumer;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.lang.TypeReference;
import cn.hutool.json.JSONUtil;
import ljl.bilibili.enums.CanalAction;
import ljl.bilibili.model.dto.CanalBean;
import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.movivideointeract.constant.InteractConstant;
import ljl.bilibili.movivideointeract.entity.mirror.MirrorVideoInfo;
import ljl.bilibili.movivideointeract.mapper.mirror.MirrorVideoInfoMapper;
import ljl.bilibili.movivideointeract.model.dto.VideoMqDTO;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.ConsumeMode;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.*;

@Slf4j
@Component
@RocketMQMessageListener(
        topic = InteractConstant.ROCKETMQ_TOPIC_VIDEO_INFO_CHANGE,
        consumerGroup = InteractConstant.ROCKETMQ_CONSUMER_GROUP_VIDEO_INFO_CHANGE,
        consumeMode = ConsumeMode.ORDERLY)
public class VideoInfoChangeConsumer extends MqConsumerTemplate<String> {

    // 使用 unmodifiableSet 保护常量集合
    private static final Set<String> RENEW_FIELDS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("title", "category", "intro", "video_url", "cover_url", "duration", "status", "create_time"))
    );

    @Resource
    private MirrorVideoInfoMapper mirrorVideoInfoMapper;

    @Override
    protected void execute(String rawJson) {
        CanalBean<VideoMqDTO> message = JSONUtil.toBean(rawJson, new TypeReference<CanalBean<VideoMqDTO>>() {}, true);

        String type = message.getType();

        // 1. 放行增、删、改三种事件
        if (!CanalAction.INSERT.name().equals(type)
                && !CanalAction.UPDATE.name().equals(type)
                && !CanalAction.DELETE.name().equals(type)) {
            return;
        }

        List<VideoMqDTO> dataList = message.getData();
        List<Map<String, Object>> oldList = message.getOld();

        for (int i = 0; i < dataList.size(); i++) {
            VideoMqDTO data = dataList.get(i);

            if (CanalAction.UPDATE.name().equals(type)) {
                Map<String, Object> changeDataMap = oldList.get(i);
                // 判断是否包含敏感字段的变更
                if (!Collections.disjoint(RENEW_FIELDS, changeDataMap.keySet())) {
                    syncChange(data, type);
                } else {
                    log.debug("视频[{}]更新了非敏感字段，跳过同步", data.getId());
                }
            } else {
                // INSERT 和 DELETE 直接进入同步逻辑
                syncChange(data, type);
            }
        }
    }

    private void syncChange(VideoMqDTO videoMqDTO, String type) {
        Long videoId = videoMqDTO.getId(); // 注意这里是你 DTO 里的 getId()

        // ================== 1. 删除逻辑 ==================
        if (CanalAction.DELETE.name().equals(type)) {
            MirrorVideoInfo existVideo = mirrorVideoInfoMapper.selectById(videoId);
            if (existVideo != null) {
                mirrorVideoInfoMapper.deleteById(videoId);
                log.info("【镜像同步】物理删除镜像视频数据: {}", videoId);
            } else {
                log.warn("【镜像同步】收到 DELETE 消息，但本地镜像表中不存在视频[{}]，忽略操作", videoId);
            }
            return; // 删除处理完直接返回
        }

        // ================== 2. 准备数据 ==================
        MirrorVideoInfo videoInfo = BeanUtil.copyProperties(videoMqDTO, MirrorVideoInfo.class);
        // 重要：显式绑定主键，应对 DTO 与 Entity 属性名不一致的问题
        videoInfo.setVideoId(videoId);

        // ================== 3. 更新与新增逻辑 ==================
        if (CanalAction.UPDATE.name().equals(type)) {
            MirrorVideoInfo existVideo = mirrorVideoInfoMapper.selectById(videoId);
            if (existVideo != null) {
                mirrorVideoInfoMapper.updateById(videoInfo);
                log.info("【镜像同步】更新镜像视频数据: {}", videoId);
            } else {
                log.warn("【镜像同步】收到 UPDATE 消息，但本地不存在视频[{}]，自动转为新增操作", videoId);
                int rows = mirrorVideoInfoMapper.insert(videoInfo);
                log.info("【镜像同步】新增状态:{}",rows>0);
            }
        } else if (CanalAction.INSERT.name().equals(type)) {
            MirrorVideoInfo existVideo = mirrorVideoInfoMapper.selectById(videoId);
            if (existVideo == null) {
                mirrorVideoInfoMapper.insert(videoInfo);
                log.info("【镜像同步】新增镜像视频数据: {}", videoId);
            } else {
                log.warn("【镜像同步】收到 INSERT 消息，但视频[{}]已存在，自动转为更新操作", videoId);
                int rows = mirrorVideoInfoMapper.updateById(videoInfo);
                log.info("【镜像同步】更新状态:{}",rows>0);
            }
        }
    }
}

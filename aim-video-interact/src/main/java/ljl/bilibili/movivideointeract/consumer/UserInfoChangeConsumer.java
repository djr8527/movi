package ljl.bilibili.movivideointeract.consumer;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.lang.TypeReference;
import cn.hutool.json.JSONUtil;
import ljl.bilibili.enums.CanalAction;
import ljl.bilibili.model.dto.CanalBean;
import ljl.bilibili.movicommonmq.service.MqConsumerTemplate;
import ljl.bilibili.movivideointeract.constant.InteractConstant;
import ljl.bilibili.movivideointeract.entity.mirror.MirrorUserInfo;
import ljl.bilibili.movivideointeract.mapper.mirror.MirrorUserInfoMapper;
import ljl.bilibili.movivideointeract.model.dto.UserMqDTO;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.ConsumeMode;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.*;

@Slf4j
@Component
@RocketMQMessageListener(
        topic = InteractConstant.ROCKETMQ_TOPIC_USER_INFO_CHANGE,
        consumerGroup = InteractConstant.ROCKETMQ_CONSUMER_GROUP_USER_INFO_CHANGE,
        consumeMode = ConsumeMode.ORDERLY)
public class UserInfoChangeConsumer extends MqConsumerTemplate<String> {

    // 冗余敏感字段，保持与数据库列名一致
    private static final Set<String> RENEW_FIELDS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("nick_name", "avatar", "intro"))
    );

    @Resource
    private MirrorUserInfoMapper mirrorUserInfoMapper;

    @Override
    protected void execute(String rawJson) {
        CanalBean<UserMqDTO> message = JSONUtil.toBean(rawJson, new TypeReference<CanalBean<UserMqDTO>>() {}, true);

        String type = message.getType();

        // 1. 放行增、删、改三种事件（彻底消除硬编码）
        if (!CanalAction.INSERT.name().equals(type)
                && !CanalAction.UPDATE.name().equals(type)
                && !CanalAction.DELETE.name().equals(type)) {
            return;
        }

        List<UserMqDTO> dataList = message.getData();
        List<Map<String, Object>> oldList = message.getOld();

        for (int i = 0; i < dataList.size(); i++) {
            UserMqDTO data = dataList.get(i);

            if (CanalAction.UPDATE.name().equals(type)) {
                Map<String, Object> changeDataMap = oldList.get(i);
                // 判断是否包含敏感字段的变更
                if (!Collections.disjoint(RENEW_FIELDS, changeDataMap.keySet())) {
                    syncChange(data, type);
                } else {
                    log.debug("用户[{}]更新了非敏感字段，跳过同步", data.getUserId());
                }
            } else {
                // INSERT 和 DELETE 直接进入同步逻辑
                syncChange(data, type);
            }
        }
    }

    private void syncChange(UserMqDTO userMqDTO, String type) {
        Long userId = userMqDTO.getUserId();

        // ================== 1. 删除逻辑 ==================
        if (CanalAction.DELETE.name().equals(type)) {
            MirrorUserInfo existUser = mirrorUserInfoMapper.selectById(userId);
            if (existUser != null) {
                mirrorUserInfoMapper.deleteById(userId);
                log.info("【镜像同步】物理删除镜像用户数据: {}", userId);
            } else {
                log.warn("【镜像同步】收到 DELETE 消息，但本地镜像表中不存在用户[{}]，忽略操作", userId);
            }
            return; // 删除处理完直接返回
        }

        // ================== 2. 准备数据 ==================
        MirrorUserInfo userInfo = BeanUtil.copyProperties(userMqDTO, MirrorUserInfo.class);

        // ================== 3. 更新与新增逻辑 ==================
        if (CanalAction.UPDATE.name().equals(type)) {
            MirrorUserInfo existUser = mirrorUserInfoMapper.selectById(userId);
            if (existUser != null) {
                mirrorUserInfoMapper.updateById(userInfo);
                log.info("【镜像同步】更新镜像用户数据: {}", userId);
            } else {
                log.warn("【镜像同步】收到 UPDATE 消息，但本地不存在用户[{}]，自动转为新增操作", userId);
                mirrorUserInfoMapper.insert(userInfo);
            }
        } else if (CanalAction.INSERT.name().equals(type)) {
            MirrorUserInfo existUser = mirrorUserInfoMapper.selectById(userId);
            if (existUser == null) {
                mirrorUserInfoMapper.insert(userInfo);
                log.info("【镜像同步】新增镜像用户数据: {}", userId);
            } else {
                log.warn("【镜像同步】收到 INSERT 消息，但用户[{}]已存在，自动转为更新操作", userId);
                mirrorUserInfoMapper.updateById(userInfo);
            }
        }
    }
}

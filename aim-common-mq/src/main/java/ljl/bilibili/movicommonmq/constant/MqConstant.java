package ljl.bilibili.movicommonmq.constant;

public class MqConstant {
    // 转码相关
    public static final String ROCKETMQ_TOPIC_TRANSCODE= "transcode";
    // 小文件同步
    public static final String ROCKETMQ_CONSUMER_GROUP_TRANSCODE_SYNC= "consumer-group-transcode-sync";
    public static final String ROCKETMQ_TAG_TRANSCODE_SYNC = "video-transcode-sync";
    // 大文件异步
    public static final String ROCKETMQ_CONSUMER_GROUP_TRANSCODE_ASYNC= "consumer-group-transcode-async";
    public static final String ROCKETMQ_TAG_TRANSCODE_ASYNC = "video-transcode-async";
    // 转码回调
    public static final String ROCKETMQ_TOPIC_TRANSCODE_CALLBACK= "transcode-callback";
    public static final String ROCKETMQ_CONSUMER_GROUP_TRANSCODE_CALLBACK= "consumer-group-transcode-callback";
    public static final String ROCKETMQ_TAG_TRANSCODE_CALLBACK = "video-transcode-callback";

    // 转码状态更新（转码开始通知）
    public static final String ROCKETMQ_TAG_TRANSCODE_STATUS_UPDATE = "video-transcode-status-update";
    public static final String ROCKETMQ_CONSUMER_GROUP_TRANSCODE_STATUS_UPDATE = "consumer-group-transcode-status-update";
    public static final String MQ_PRODUCER_RETRY_KEY_TRANSCODE_STATUS_UPDATE = "video:transcode-status-update:retry:";

    // 转码相关 rediskey
    public static final String MQ_PRODUCER_RETRY_KEY_TRANSCODE = "video:transcode:retry:";
    public static final String MQ_PRODUCER_RETRY_KEY_TRANSCODE_CALLBACK = "video:transcode-callback:retry:";
    public static final String MQ_DEDUP_KEY = "mq:dedup:";
}

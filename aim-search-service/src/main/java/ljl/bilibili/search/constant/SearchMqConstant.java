package ljl.bilibili.search.constant;

public class SearchMqConstant {

    /** Canal binlog 变更消息 topic */
    public static final String ROCKETMQ_TOPIC_CANAL_SEARCH = "topic-canal-search";

    /** Canal 消息消费者组 */
    public static final String ROCKETMQ_CONSUMER_GROUP_CANAL_SEARCH = "consumer-group-canal-search";
    public static final String ROCKETMQ_TOPIC_USER_INFO_CHANGE = "topic_user_change";
    public static final String ROCKETMQ_CONSUMER_GROUP_CANAL_USER_INFO = "consumer-group-canal-user-info-search";
    public static final String ROCKETMQ_TOPIC_VIDEO_INFO_CHANGE = "topic_video_change";
    public static final String ROCKETMQ_CONSUMER_GROUP_CANAL_VIDEO_INFO = "consumer-group-video-info-search";
}

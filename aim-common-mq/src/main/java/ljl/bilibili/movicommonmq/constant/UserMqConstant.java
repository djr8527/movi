package ljl.bilibili.movicommonmq.constant;

public class UserMqConstant {
    public static final String ROCKETMQ_TOPIC_USER_STATS= "topic-user-stats";
    public static final String ROCKETMQ_TAG_USER_STATS= "tag-user-stats";
    public static final String ROCKETMQ_CONSUMER_GROUP_USER_STATS= "consumer-group-transcode-user-stats";
    public static final String MQ_PRODUCER_RETRY_KEY_USER_STAT = "interaction:user-stats:retry:";
}

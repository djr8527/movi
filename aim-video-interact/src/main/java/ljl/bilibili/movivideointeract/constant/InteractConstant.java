package ljl.bilibili.movivideointeract.constant;

import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class InteractConstant {
    // StatLocalBuffer
    public static final String DELIMITER = ":";
    public static final Long EVICTION_THRESHOLD = 24 * 60 * 60 * 1000L;

    // ContentAuthorCache
    public static final Long NULL_AUTHOR_ID = -1L;// 定义一个"空值对象"，用于防止缓存穿透
    public static final long DURATION_NORMAL = TimeUnit.MINUTES.toNanos(30);// 正常过期时间 (30分钟)
    public static final long DURATION_NULL = TimeUnit.MINUTES.toNanos(1);// 空值过期时间 (1分钟)

    // mq点赞相关
    public static final String ROCKETMQ_TOPIC_LIKE = "like";
    public static final String ROCKETMQ_CONSUMER_GROUP_LIKE_NOTICE = "consumer-group-like-notice";
    public static final String ROCKETMQ_CONSUMER_GROUP_LIKE_RECORD = "consumer-group-like-record";
    public static final String ROCKETMQ_TAG_LIKE = "tag-like";
    public static final String ROCKETMQ_TAG_UNLIKE = "tag-unlike";

    // mq评论发布与删除，mq评论通知
    public static final String ROCKETMQ_TOPIC_COMMENT = "comment";
    public static final String ROCKETMQ_CONSUMER_GROUP_COMMENT_NOTICE = "consumer-group-comment-notice";
    public static final String ROCKETMQ_CONSUMER_GROUP_COMMENT_RECORD = "consumer-group-comment-record";
    public static final String ROCKETMQ_TAG_COMMENT = "tag-comment-pub";
    public static final String ROCKETMQ_TAG_UNCOMMENT = "tag-comment-del";
    // mq评论热榜
    public static final String ROCKETMQ_TOPIC_COMMENT_HOT_REBUILD = "comment-hot-rebuild";
    public static final String ROCKETMQ_CONSUMER_GROUP_COMMENT_HOT = "consumer-group-comment-hot";
    public static final String ROCKETMQ_TAG_COMMENT_HOT = "tag-comment-hot";

    // mq历史记录
    public static final String ROCKETMQ_TOPIC_PLAY_HISTORY = "play-history";
    public static final String ROCKETMQ_CONSUMER_GROUP_PLAY_HISTORY = "consumer-group-play-history";
    public static final String ROCKETMQ_TAG_PLAY_HISTORY = "tag-comment-play-history";
    public static final String ROCKETMQ_TAG_DELETE_PLAY_HISTORY = "tag-comment-delete-play-history";

    // mq数据变更
    public static final String ROCKETMQ_TOPIC_USER_INFO_CHANGE = "topic_user_change";
    public static final String ROCKETMQ_CONSUMER_GROUP_USER_INFO_CHANGE = "consumer-group-user-change";

    public static final String ROCKETMQ_TOPIC_VIDEO_INFO_CHANGE = "topic_video_change";
    public static final String ROCKETMQ_CONSUMER_GROUP_VIDEO_INFO_CHANGE = "consumer-group-video-change";
}

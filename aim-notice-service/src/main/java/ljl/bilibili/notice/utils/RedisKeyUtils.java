package ljl.bilibili.notice.utils;

import ljl.bilibili.movicommonmq.model.enums.NoticeTypeEnum;

public class RedisKeyUtils {
    public static final String UNREAD_COUNT_KEY_FORMAT = "notice:unread:count:%d";
    private static final String AGG_KEY_FORMAT = "notice:agg:%d:%d:%d";

    public static String get_key_agg(Long receiverId, Integer type, Long targetId) {
        return String.format(AGG_KEY_FORMAT, receiverId, type, targetId);
    }

    public static String get_key_unread_count(Long userId) {
        return String.format(UNREAD_COUNT_KEY_FORMAT, userId);
    }

    public static String get_filed_unread_count(NoticeTypeEnum type){
        return String.valueOf(type.getCode());
    }
}

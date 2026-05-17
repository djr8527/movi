package ljl.bilibili.userservice.constant;
import cn.hutool.core.util.RandomUtil;

public class UserConstant {
    public static final Long EXPIRE_TIME_COLL = 7 * 24 * 60 * 60L;//加随机值防止缓存雪崩
    public static final Long EXPIRE_TIME_CNT = 30 * 24 * 60 * 60L;

    public static final String IDOL_COUNT_KEY_PREFIX = "usercenter:idol:count:";//粉丝数量
    public static final String FANS_COUNT_KEY_PREFIX = "usercenter:fans:count:";//粉丝数量
    public static final String FANS_RECENTLY_KEY_PREFIX = "usercenter:fans_recently:";//粉丝列表（最近1000个）
    public static final String IDOL_KEY_PREFIX = "usercenter:idol:";//关注列表

    public static final Integer FOLLOWER_SHOW_THRESH = 1000;

}

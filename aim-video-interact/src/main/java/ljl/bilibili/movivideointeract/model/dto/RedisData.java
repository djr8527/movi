package ljl.bilibili.movivideointeract.model.dto;

import lombok.Data;

@Data
public class RedisData<T> {
    // 业务数据 (例如：Long类型的点赞数，或者 UserInfo 对象)
    private T data;

    // 逻辑过期时间 (时间戳)
    private Long expireTime;
}
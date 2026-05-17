package ljl.bilibili.movicommonmq.model.entity;

import java.io.Serializable;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@Data
@TableName("t_mq_error_log")
public class MqErrorLog implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;
    /**
     * 消息ID
     */
    private String msgId;
    /**
     * 业务Key
     */
    private String msgKey;
    /**
     * Topic
     */
    private String topic;
    /**
     * 消息体内容
     */
    private String payload;
    /**
     * 异常堆栈
     */
    private String exceptionMsg;
    /**
     * 重试次数
     */
    private Integer retryTimes;
    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    /**
     * 0-未处理, 1-已重试
     */
    private Integer status;

}

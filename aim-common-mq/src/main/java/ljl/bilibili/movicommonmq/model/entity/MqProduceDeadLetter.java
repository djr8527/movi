package ljl.bilibili.movicommonmq.model.entity;

import java.io.Serializable;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.*;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
* MQ生产端发送失败死信表
*/
@Data
@NoArgsConstructor
@AllArgsConstructor
@TableName("mq_produce_dead_letter")
public class MqProduceDeadLetter implements Serializable {

    /**
    * 主键ID
    */
    @ApiModelProperty("主键ID")
    @TableId(type = IdType.AUTO)
    private Long id;
    /**
    * MQ Topic
    */
    @ApiModelProperty("MQ Topic")
    private String topic;
    /**
    * MQ Tags
    */
    @ApiModelProperty("MQ Tags")
    private String tags;
    /**
    * 业务Key
    */
    @ApiModelProperty("业务Key")
    private String msgKey;
    /**
    * 消息体(JSON字符串)
    */
    @ApiModelProperty("消息体(JSON字符串)")
    private String msgBody;
    /**
    * 处理状态: 0-待处理, 1-重发成功, 2-已忽略/人工废弃
    */
    @ApiModelProperty("处理状态: 0-待处理, 1-重发成功, 2-已忽略/人工废弃")
    private Integer status;
    /**
    * Redis阶段重试次数
    */
    @ApiModelProperty("Redis阶段重试次数")
    private Integer retryCount;
    /**
    * 最后一次失败原因(截断)
    */
    @ApiModelProperty("最后一次失败原因(截断)")
    private String errorReason;
    /**
    * 入库时间
    */
    @ApiModelProperty("入库时间")
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    /**
    * 处理时间
    */
    @ApiModelProperty("处理时间")
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}

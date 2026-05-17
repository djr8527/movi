package ljl.bilibili.transcode.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import ljl.bilibili.enums.status.TranscodeStatus;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Map;

@TableName(value = "t_transcode_task",autoResultMap = true)
@ApiModel("视频转码任务表")
@Data
public class TranscodeTask implements Serializable {

    /**
     * 主键ID (自增)
     */
    @TableId(type = IdType.AUTO)
    @ApiModelProperty("主键ID (自增)")
    private Long id;
    /**
     * 源文件MD5 (核心去重依据)
     */
    @ApiModelProperty("源文件MD5 (核心去重依据)")
    private String fileMd5;
    /**
     * 文件大小 (字节)
     */
    @ApiModelProperty("文件大小 (字节)")
    private Long fileSize;
    /**
     * 源文件 ObjectKey
     */
    @ApiModelProperty("源文件 ObjectKey")
    private String objectSource;
    /**
     * 目标 ObjectKey (如 .m3u8 路径)
     */
    @ApiModelProperty("目标 ObjectKey (如 .m3u8 路径)")
    private String objectTarget;
    /**
     * 任务状态: 0-等待中, 1-进行中, 2-成功, 3-失败
     */
    @ApiModelProperty("任务状态: 0-等待中, 1-进行中, 2-成功, 3-失败,4-大文件等待上传，5-大文件上传中")
    private TranscodeStatus status;

    /**
     * 重试次数
     */
    @ApiModelProperty("重试次数")
    private Integer retryCount;
    /**
     * 元数据 (JSON格式，存视频时长、分辨率、码率等)
     */
    @ApiModelProperty("元数据 (JSON格式，存视频时长、分辨率、码率等)")
    @TableField(typeHandler = JacksonTypeHandler.class)
    private Map<String, Object> metaData;
    /**
     * 开始转码时间
     */
    @ApiModelProperty("开始转码时间")
    private LocalDateTime startTime;
    /**
     * 结束转码时间
     */
    @ApiModelProperty("结束转码时间")
    private LocalDateTime finishTime;
    /**
     * 创建时间
     */
    @ApiModelProperty("创建时间")
    private LocalDateTime createTime;
    /**
     * 更新时间
     */
    @ApiModelProperty("更新时间")
    private LocalDateTime updateTime;



}

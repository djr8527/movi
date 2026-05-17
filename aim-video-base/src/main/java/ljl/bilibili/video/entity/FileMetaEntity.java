package ljl.bilibili.video.entity;

import com.baomidou.mybatisplus.annotation.*;
import io.swagger.annotations.ApiModelProperty;
import ljl.bilibili.video.model.enums.FileMetaDeleteStatus;
import ljl.bilibili.video.model.enums.FileMetaExistStatus;
import ljl.bilibili.enums.status.TranscodeStatus;
import lombok.Builder;
import lombok.Data;
import lombok.experimental.Accessors;
import java.io.Serializable;
import java.time.LocalDateTime;


@Data
@Accessors(chain = true)
@Builder
@TableName("t_file_meta")
public class FileMetaEntity implements Serializable {

    @ApiModelProperty("主键id")
    @TableId(type = IdType.AUTO)
    private Long id;
    /**
    * 文件指纹(主键)
    */
    @ApiModelProperty("文件指纹(主键)")
    private String fileMd5;
    /**
    * 文件大小(字节)
    */
    @ApiModelProperty("文件大小(字节)")
    private Long fileSize;
    /**
    * MIME类型(video/mp4)
    */
    @ApiModelProperty("MIME类型(video/mp4)")
    private String contentType;

    /**
    * MinIO存储路径 (例如: videos/a1b2c3d4.mp4)
    */
    @ApiModelProperty("MinIO存储路径 (例如: videos/a1b2c3d4.mp4)")
    private String objectKeySource;
    /**
    * minio上转码视频m3u8索引文件存储的key
    */
    @ApiModelProperty("minio上转码视频m3u8索引文件存储的key")
    private String objectKeyTarget;
    /**
     * minio上转码视频m3u8索引文件存储的key
     */
    @ApiModelProperty("minio上封面存储的key")
    private String objectKeyCover;
    /**
    * 转码状态，0-未转码，1-转码中，2-已转码
    */
    @ApiModelProperty("转码状态，0-未转码，1-转码中，2-已转码")
    private TranscodeStatus transcodingStatus;
    /**
    * 引用计数 (多少个任务引用了此文件)
    */
    @ApiModelProperty("引用计数 (多少个任务引用了此文件)")
    private Integer refCount;
    /**
    * 是否物理存在: 0-未完成, 1-已存在
    */
    @ApiModelProperty("是否物理存在: 0-未完成, 1-已存在")
    private FileMetaExistStatus isUploaded;
    /**
    * 软删除标记:0-无需删除 1-需要删除
    */
    @ApiModelProperty("软删除标记:0-无需删除 1-需要删除")
    private FileMetaDeleteStatus deleteFlag;
    /**
    * 创建时间
    */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    /**
    * 最近更新时间
    */
    @ApiModelProperty("最近更新时间")
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}

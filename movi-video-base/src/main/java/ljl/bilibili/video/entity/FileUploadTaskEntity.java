package ljl.bilibili.video.entity;

import com.baomidou.mybatisplus.annotation.*;
import io.swagger.annotations.ApiModelProperty;
import ljl.bilibili.video.model.enums.MultiPartUploadTaskStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;


@Data
@Accessors(chain = true)
@Builder
@AllArgsConstructor
@NoArgsConstructor
@TableName("t_file_upload_task")
public class FileUploadTaskEntity implements Serializable {

    /**
    * 主键id
    */
    @ApiModelProperty("主键id")
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /**
    * 上传用户ID
    */
    @ApiModelProperty("上传用户ID")
    private Long userId;
    /**
    * 关联物理文件的MD5
    */
    @ApiModelProperty("关联物理文件的MD5")
    private String fileMd5;
    /**
    * 用户命名的文件名
    */
    @ApiModelProperty("用户命名的文件名")
    private String fileName;
    /**
    * MinIO分片上传ID (仅在 status=0/1 时有效)
    */
    @ApiModelProperty("MinIO分片上传ID (仅在 status=0/1 时有效)")
    private String uploadId;
    /**
    * 总分片数
    */
    @ApiModelProperty("总分片数")
    private Integer chunkTotal;
    /**
    * 断点续传指定分片大小，避免分片大小不统一
    */
    @ApiModelProperty("断点续传指定分片大小，避免分片大小不统一")
    private Integer chunkSize;
    /**
    * 0-初始化, 1-上传中, 2-合并中, 3-成功(秒传/上传), 4-失败
    */
    @ApiModelProperty("0-初始化, 1-上传中, 2-合并中, 3-成功(秒传/上传), 4-失败")
    private MultiPartUploadTaskStatus status;
    /**
    * 创建时间
    */
    @ApiModelProperty("创建时间")
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    /**
    * 最近更新时间
    */
    @ApiModelProperty("最近更新时间")
    @TableField(fill=FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}

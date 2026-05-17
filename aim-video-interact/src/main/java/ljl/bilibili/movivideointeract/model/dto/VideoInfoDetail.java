package ljl.bilibili.movivideointeract.model.dto;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
public class VideoInfoDetail implements Serializable {
    private Long videoId;//视频id
    private String title;//视频标题
    private String intro;//视频简介
    private String videoUrl;//视频连接
    private String coverUrl;//封面连接
    private Integer duration;//视频时长，秒
    private Integer status;//视频状态
    private LocalDateTime createTime;//发布时间
}

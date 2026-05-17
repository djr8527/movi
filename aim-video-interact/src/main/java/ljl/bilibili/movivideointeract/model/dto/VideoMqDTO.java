package ljl.bilibili.movivideointeract.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class VideoMqDTO {
    /**
     * 源视频ID
     */
    private Long id;
    /**
     * 作者id
     */
    private Long userId;
    /**
     * 视频名称
     */
    private String title;
    /**
     * 视频简介
     */
    private String intro;
    /**
     * 视频类别
     */
    private Integer category;
    /**
     * 视频播放地址
     */
    private String videoUrl;
    /**
     * 视频封面地址
     */
    private String coverUrl;
    /**
     * 视频状态
     */
    private Integer status;
    /**
     * 视频长度(秒)
     */
    private Integer duration;
    /**
     * 原视频创建时间
     */
    private LocalDateTime createTime;
    /**
     * 本地同步更新时间
     */
    private LocalDateTime updateTime;
}

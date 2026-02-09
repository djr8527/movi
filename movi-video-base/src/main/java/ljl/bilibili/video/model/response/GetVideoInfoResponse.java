package ljl.bilibili.video.model.response;

import cn.hutool.system.UserInfo;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import ljl.bilibili.model.dto.UserInfoDTO;
import ljl.bilibili.video.model.enums.VideoCategoryEnum;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Slf4j
@ApiModel("查询视频信息响应")
public class GetVideoInfoResponse {

    // ================= 1. 视频核心元数据 =================

    @ApiModelProperty("视频ID")
    private Long id;

    @ApiModelProperty("视频标题")
    private String name;

    @ApiModelProperty("视频简介")
    private String intro; // 或者是 desc

    @ApiModelProperty("视频播放地址 (M3U8/MP4 完整CDN链接)")
    private String videoUrl;

    @ApiModelProperty("视频封面地址 (完整CDN链接)")
    private String coverUrl;

    @ApiModelProperty("视频分类 (如: 科技, 生活)")
    private VideoCategoryEnum category;


    @ApiModelProperty("发布时间")
    private LocalDateTime createTime; // 前端通常需要转为 "2小时前" 或 "yyyy-MM-dd"

    // ================= 2. UP主(作者)信息 =================
    // 建议封装成内部类或者单独的 UserVO，避免字段铺平太乱
    @ApiModelProperty("作者信息")
    private UserInfoDTO userInfo;

    // ================= 3. 统计数据 (通常来自 Redis) =================

    @ApiModelProperty("播放量")
    private Integer playCount;

    @ApiModelProperty("点赞数")
    private Integer likeCount;

    @ApiModelProperty("收藏数")
    private Integer commentCount;

    @ApiModelProperty("收藏数")
    private Integer collectCount;

    @ApiModelProperty("弹幕数")
    private Integer danmakuCount;

    // ================= 4. 当前用户交互状态 (用于UI高亮) =================
    // 注意：如果用户未登录，这些全是 false

    @ApiModelProperty("是否已点赞")
    private Boolean isLiked;

    @ApiModelProperty("是否已收藏")
    private Boolean isCollected;

    @ApiModelProperty("是否关注了作者")
    private Boolean isFollow;


}

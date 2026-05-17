package ljl.bilibili.video.service.admin.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.video.entity.VideoInfoEntity;
import ljl.bilibili.video.mapper.VideoInfoMapper;
import ljl.bilibili.video.model.enums.VideoCategoryEnum;
import ljl.bilibili.video.model.enums.VideoStatus;
import ljl.bilibili.video.model.request.admin.VideoAuditRequest;
import ljl.bilibili.video.model.request.admin.VideoTakedownRequest;
import ljl.bilibili.video.model.response.admin.AdminVideoVO;
import ljl.bilibili.video.service.admin.AdminVideoService;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class AdminVideoServiceImpl implements AdminVideoService {

    @Resource
    private VideoInfoMapper videoInfoMapper;

    @Override
    public PageResult<AdminVideoVO> listVideos(Integer status, Integer category, String keyword, Integer page, Integer size) {
        Page<VideoInfoEntity> pageParam = new Page<>(page, size);
        LambdaQueryWrapper<VideoInfoEntity> wrapper = new LambdaQueryWrapper<VideoInfoEntity>()
                .eq(status != null, VideoInfoEntity::getStatus, status)
                .eq(category != null, VideoInfoEntity::getCategory, category)
                .like(StrUtil.isNotBlank(keyword), VideoInfoEntity::getTitle, keyword)
                .orderByDesc(VideoInfoEntity::getCreateTime);

        Page<VideoInfoEntity> result = videoInfoMapper.selectPage(pageParam, wrapper);
        if (result.getRecords().isEmpty()) {
            return PageResult.empty();
        }

        List<AdminVideoVO> voList = result.getRecords().stream()
                .map(this::toVO)
                .collect(Collectors.toList());

        return PageResult.of(voList, result.getTotal());
    }

    @Override
    public void auditVideo(VideoAuditRequest request) {
        int statusCode = Boolean.TRUE.equals(request.getApproved())
                ? VideoStatus.PUBLISHED.getCode()
                : VideoStatus.REJECTED.getCode();

        LambdaUpdateWrapper<VideoInfoEntity> wrapper = new LambdaUpdateWrapper<VideoInfoEntity>()
                .eq(VideoInfoEntity::getId, request.getVideoId())
                .set(VideoInfoEntity::getStatus, statusCode)
                .set(VideoInfoEntity::getAuditReason, request.getAuditReason());

        videoInfoMapper.update(null, wrapper);
    }

    @Override
    public void takedownVideo(VideoTakedownRequest request) {
        LambdaUpdateWrapper<VideoInfoEntity> wrapper = new LambdaUpdateWrapper<VideoInfoEntity>()
                .eq(VideoInfoEntity::getId, request.getVideoId())
                .set(VideoInfoEntity::getStatus, VideoStatus.TAKEN_DOWN.getCode())
                .set(VideoInfoEntity::getAuditReason, request.getAuditReason());

        videoInfoMapper.update(null, wrapper);
    }

    private AdminVideoVO toVO(VideoInfoEntity entity) {
        AdminVideoVO vo = new AdminVideoVO();
        vo.setId(entity.getId());
        vo.setUserId(entity.getUserId());
        vo.setTitle(entity.getTitle());
        vo.setCategory(entity.getCategory() != null ? entity.getCategory().getDesc() : null);
        vo.setIntro(entity.getIntro());
        vo.setCoverUrl(entity.getCoverUrl());
        vo.setDuration(entity.getDuration());
        vo.setStatus(entity.getStatus());
        vo.setAuditReason(entity.getAuditReason());
        vo.setTranscodeStatus(entity.getTranscodeStatus() != null ? entity.getTranscodeStatus().getCode() : null);
        vo.setCreateTime(entity.getCreateTime());
        return vo;
    }
}

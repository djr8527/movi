package ljl.bilibili.video.controller.admin;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.video.model.request.admin.VideoAuditRequest;
import ljl.bilibili.video.model.request.admin.VideoTakedownRequest;
import ljl.bilibili.video.model.response.admin.AdminVideoVO;
import ljl.bilibili.video.service.admin.AdminVideoService;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.validation.Valid;

@RestController
@RequestMapping("/api/v1/admin/video")
@Slf4j
@Api(tags = "后台管理-视频审核")
public class AdminVideoController {

    @Resource
    private AdminVideoService adminVideoService;

    @ApiOperation("视频列表")
    @GetMapping("/list")
    public Result<PageResult<AdminVideoVO>> listVideos(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Integer category,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer size) {
        return Result.data(adminVideoService.listVideos(status, category, keyword, page, size));
    }

    @ApiOperation("审核视频")
    @PostMapping("/audit")
    public Result<Void> auditVideo(@Valid @RequestBody VideoAuditRequest request) {
        adminVideoService.auditVideo(request);
        return Result.success();
    }

    @ApiOperation("下架视频")
    @PostMapping("/takedown")
    public Result<Void> takedownVideo(@Valid @RequestBody VideoTakedownRequest request) {
        adminVideoService.takedownVideo(request);
        return Result.success();
    }
}

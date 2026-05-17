package ljl.bilibili.search.controller;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.search.service.SyncService;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;

@RestController
@RequestMapping("/api/v1/sync")
@Api(tags = "数据同步")
@Slf4j
@CrossOrigin(value = "*")
public class SyncController {

    @Resource
    private SyncService syncService;

    @PostMapping("/videos")
    @ApiOperation("全量同步视频到ES和Redis")
    public Result<String> syncVideos() {
        String result = syncService.syncAllVideos();
        return Result.data(result);
    }

    @PostMapping("/ranking")
    @ApiOperation("初始化排行榜")
    public Result<String> initRanking() {
        String result = syncService.initRanking();
        return Result.data(result);
    }
}

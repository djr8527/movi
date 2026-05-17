package ljl.bilibili.search.controller;

import ljl.bilibili.search.service.SyncService;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;

@RestController
@RequestMapping("/api/v1/admin/sync")
@Slf4j
public class AdminSyncController {

    @Resource
    private SyncService syncService;

    @PostMapping("/full/video")
    public Result<String> syncAllVideos() {
        String msg = syncService.syncAllVideos();
        return Result.data(msg);
    }

    @PostMapping("/full/user")
    public Result<String> syncAllUsers() {
        String msg = syncService.syncAllUsers();
        return Result.data(msg);
    }
}

package ljl.bilibili.notice.controller;

import ljl.bilibili.context.UserContext;
import ljl.bilibili.notice.model.request.NoticeListRequest;
import ljl.bilibili.notice.model.request.ReadAllRequest;
import ljl.bilibili.notice.model.response.NoticeListResponse;
import ljl.bilibili.notice.model.response.NoticeUnReadCountResponse;
import ljl.bilibili.notice.service.NoticeService;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

@RestController
@RequestMapping("/api/v1/notice")
@CrossOrigin("*")
@Slf4j
public class NoticeController {

    @Resource
    private NoticeService noticeService;

    /**
     * 查询未读数
     */
    @GetMapping("/checkUnReadCount")
    public Result<NoticeUnReadCountResponse> checkUnReadCount() {
        Long userId = UserContext.getUserId();
        return Result.success(noticeService.checkUnReadCount(userId));
    }

    /**
     * 按类型分页查询消息列表
     */
    @GetMapping("/list")
    public Result<PageResult<NoticeListResponse>> list(NoticeListRequest request) {
        Long userId = UserContext.getUserId();
        return Result.success(noticeService.listByType(userId, request.getType(), request.getPage(), request.getSize()));
    }

    /**
     * 按类型标记全部已读
     */
    @PostMapping("/readAll")
    public Result<Void> readAll(@RequestBody ReadAllRequest request) {
        Long userId = UserContext.getUserId();
        noticeService.readAll(userId, request.getType());
        return Result.success();
    }

    /**
     * 标记单条已读
     */
    @PostMapping("/read/{noticeId}")
    public Result<Void> readOne(@PathVariable Long noticeId) {
        Long userId = UserContext.getUserId();
        noticeService.readOne(userId, noticeId);
        return Result.success();
    }
}

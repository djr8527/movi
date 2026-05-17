package ljl.bilibili.search.controller;

import cn.hutool.core.util.StrUtil;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.context.UserContext;
import ljl.bilibili.search.model.request.UserSearchRequest;
import ljl.bilibili.search.model.request.VideoSearchRequest;
import ljl.bilibili.search.model.response.UserSearchVO;
import ljl.bilibili.search.model.response.VideoSearchVO;
import ljl.bilibili.search.service.SearchService;
import ljl.bilibili.util.IdUtil;
import ljl.bilibili.util.PageResult;
import ljl.bilibili.util.Result;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import java.util.List;

@RestController
@RequestMapping("/api/v1/search")
@Api(tags = "搜索")
@CrossOrigin(value = "*")
public class SearchController {

    @Resource
    private SearchService searchService;

    @GetMapping("/video")
    @ApiOperation("视频关键词搜索")
    public Result<PageResult<VideoSearchVO>> searchVideo(VideoSearchRequest request) {
        Long authorId = StrUtil.isNotBlank(request.getAuthorUid())
                ? IdUtil.decode(request.getAuthorUid()) : null;
        return Result.data(searchService.searchVideo(request, authorId));
    }

    @GetMapping("/user")
    @ApiOperation("用户关键词搜索")
    public Result<PageResult<UserSearchVO>> searchUser(UserSearchRequest request) {
        Long currentUserId = UserContext.getUserId();
        return Result.data(searchService.searchUser(request, currentUserId));
    }

    @GetMapping("/suggestion")
    @ApiOperation("搜索联想")
    public Result<List<String>> getSuggestion(@RequestParam String prefix) {
        return Result.data(searchService.getSuggestion(prefix));
    }

    @PostMapping("/history")
    @ApiOperation("记录搜索关键词")
    public Result<Void> recordHistory(@RequestParam String keyword) {
        searchService.recordSearchHistory(keyword);
        return Result.success();
    }
}

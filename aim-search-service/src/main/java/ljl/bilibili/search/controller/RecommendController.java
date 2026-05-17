package ljl.bilibili.search.controller;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import ljl.bilibili.search.model.request.CursorPageRequest;
import ljl.bilibili.search.model.response.CursorPageResult;
import ljl.bilibili.search.model.response.VideoSearchVO;
import ljl.bilibili.search.service.RecommendService;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import java.util.List;

@RestController
@RequestMapping("/api/v1/recommend")
@Api(tags = "推荐")
@Slf4j
@CrossOrigin(value = "*")
public class RecommendController {

    @Resource
    private RecommendService recommendService;

    @GetMapping("/home")
    @ApiOperation("首页推荐")
    public Result<CursorPageResult<VideoSearchVO>> homeRecommend(
            @ApiParam("游标，首页传空") @RequestParam(required = false) String cursor,
            @ApiParam("每页条数") @RequestParam(required = false, defaultValue = "20") Integer size) {
        CursorPageRequest request = new CursorPageRequest();
        request.setCursor(cursor);
        request.setSize(size);
        return Result.data(recommendService.homeRecommend(request));
    }

    @GetMapping("/category/{category}")
    @ApiOperation("分区推荐")
    public Result<CursorPageResult<VideoSearchVO>> categoryRecommend(
            @ApiParam("分区编码") @PathVariable String category,
            @ApiParam("游标，首页传空") @RequestParam(required = false) String cursor,
            @ApiParam("每页条数") @RequestParam(required = false, defaultValue = "20") Integer size) {
        CursorPageRequest request = new CursorPageRequest();
        request.setCursor(cursor);
        request.setSize(size);
        return Result.data(recommendService.categoryRecommend(category, request));
    }

    @GetMapping("/related/{videoId}")
    @ApiOperation("相似视频推荐")
    public Result<List<VideoSearchVO>> relatedRecommend(
            @ApiParam("视频ID") @PathVariable Long videoId,
            @ApiParam("返回条数") @RequestParam(required = false, defaultValue = "10") Integer size) {
        return Result.data(recommendService.relatedRecommend(videoId, size));
    }
}

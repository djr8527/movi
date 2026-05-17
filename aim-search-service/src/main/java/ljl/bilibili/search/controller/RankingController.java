package ljl.bilibili.search.controller;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import ljl.bilibili.search.model.enums.RankingPeriod;
import ljl.bilibili.search.model.response.RankingVO;
import ljl.bilibili.search.service.RankingService;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import java.util.List;

@RestController
@RequestMapping("/api/v1/ranking")
@Api(tags = "排行榜")
@Slf4j
@CrossOrigin(value = "*")
public class RankingController {

    @Resource
    private RankingService rankingService;

    @GetMapping("/{period}")
    @ApiOperation("获取排行榜")
    public Result<List<RankingVO>> getRanking(
            @ApiParam("排行榜周期：daily/weekly/monthly/yearly/alltime") @PathVariable String period,
            @ApiParam("返回条数") @RequestParam(required = false, defaultValue = "100") Integer size) {
        RankingPeriod rankingPeriod = RankingPeriod.fromValue(period);
        return Result.data(rankingService.getRanking(rankingPeriod, size));
    }
}

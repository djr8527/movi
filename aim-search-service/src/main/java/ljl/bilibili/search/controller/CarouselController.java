package ljl.bilibili.search.controller;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.search.model.response.CarouselVideoVO;
import ljl.bilibili.search.service.CarouselService;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.List;

/**
 * 轮播视频（前台）
 */
@RestController
@RequestMapping("/api/v1/carousel")
@Api(tags = "轮播视频")
@Slf4j
@CrossOrigin(value = "*")
public class CarouselController {

    @Resource
    private CarouselService carouselService;

    @GetMapping("/list")
    @ApiOperation("查询轮播视频列表")
    public Result<List<CarouselVideoVO>> getCarouselList() {
        return Result.data(carouselService.getCarouselList());
    }
}

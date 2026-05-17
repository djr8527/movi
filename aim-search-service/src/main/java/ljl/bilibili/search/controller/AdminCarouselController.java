package ljl.bilibili.search.controller;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import ljl.bilibili.search.model.request.AddCarouselRequest;
import ljl.bilibili.search.model.request.BatchStatusRequest;
import ljl.bilibili.search.model.request.UpdateSortRequest;
import ljl.bilibili.search.model.response.CarouselVideoVO;
import ljl.bilibili.search.service.CarouselService;
import ljl.bilibili.util.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.validation.Valid;
import java.util.List;

/**
 * 轮播视频管理（管理员）
 */
@RestController
@RequestMapping("/api/v1/admin/carousel")
@Api(tags = "轮播视频管理(管理员)")
@Slf4j
public class AdminCarouselController {

    @Resource
    private CarouselService carouselService;

    @GetMapping("/list")
    @ApiOperation("查询所有轮播视频")
    public Result<List<CarouselVideoVO>> getAllCarouselList() {
        return Result.data(carouselService.getAllCarouselList());
    }

    @PostMapping("/add")
    @ApiOperation("添加轮播视频")
    public Result<Void> addCarousel(@RequestBody @Valid AddCarouselRequest request) {
        carouselService.addCarousel(request);
        return Result.success();
    }

    @PostMapping("/status")
    @ApiOperation("批量修改轮播状态")
    public Result<Void> batchUpdateStatus(@RequestBody @Valid BatchStatusRequest request) {
        carouselService.batchUpdateStatus(request);
        return Result.success();
    }

    @PostMapping("/sort")
    @ApiOperation("更新排序")
    public Result<Void> updateSort(@RequestBody @Valid UpdateSortRequest request) {
        carouselService.updateSort(request);
        return Result.success();
    }

    @PostMapping("/delete/{id}")
    @ApiOperation("删除轮播视频")
    public Result<Void> deleteCarousel(
            @ApiParam(value = "轮播记录ID", required = true) @PathVariable Long id) {
        carouselService.deleteCarousel(id);
        return Result.success();
    }
}

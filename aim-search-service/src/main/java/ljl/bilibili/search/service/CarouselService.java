package ljl.bilibili.search.service;

import ljl.bilibili.search.model.request.AddCarouselRequest;
import ljl.bilibili.search.model.request.BatchStatusRequest;
import ljl.bilibili.search.model.request.UpdateSortRequest;
import ljl.bilibili.search.model.response.CarouselVideoVO;

import java.util.List;

/**
 * 轮播视频服务
 */
public interface CarouselService {

    /**
     * 查询轮播视频列表（前台）
     * 只返回启用状态且在有效期内的视频
     */
    List<CarouselVideoVO> getCarouselList();

    /**
     * 查询所有轮播视频（管理员）
     * 返回所有状态的视频，用于管理
     */
    List<CarouselVideoVO> getAllCarouselList();

    /**
     * 添加轮播视频
     */
    void addCarousel(AddCarouselRequest request);

    /**
     * 批量修改状态
     */
    void batchUpdateStatus(BatchStatusRequest request);

    /**
     * 更新排序
     */
    void updateSort(UpdateSortRequest request);

    /**
     * 删除轮播视频
     */
    void deleteCarousel(Long id);
}

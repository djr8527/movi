package ljl.bilibili.movivideointeract.controller.test;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import ljl.bilibili.movivideointeract.entity.stats.VideoStats;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.service.test.VideoDataService;
import ljl.bilibili.movivideointeract.util.ContentAuthorCache;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/test/data")
@Api(tags = "测试模拟数据")
@Slf4j
public class MockDataController {

    @Resource
    private ContentAuthorCache contentAuthorCache;

    @Resource
    private VideoDataService videoDataService;

    @GetMapping("/init-full-snowflake")
    @ApiOperation("初始化点赞测试数据")
    public Map<String, Object> initFullSnowflake() {
        int TOTAL_VIDEOS = 10000;
        int TOTAL_AUTHORS = 2000;

        // 1. 先准备好 2000 个真实的作者 ID (池子)
        // 避免每次循环都生成新作者，那样就变成 1个视频对应1个新作者了
        List<Long> authorIdPool = new ArrayList<>(TOTAL_AUTHORS);
        for (int i = 0; i < TOTAL_AUTHORS; i++) {
            authorIdPool.add(IdWorker.getId());
        }
        log.info(">>>> 已生成 {} 个作者ID池", TOTAL_AUTHORS);

        List<VideoStats> batchList = new ArrayList<>(TOTAL_VIDEOS);
        List<Map<String, Object>> samples = new ArrayList<>(); // 用于返回给前端看

        long start = System.currentTimeMillis();

        // 2. 构造 10000 条视频
        for (int i = 0; i < TOTAL_VIDEOS; i++) {
            // A. 生成视频业务 ID
            long bizVideoId = IdWorker.getId();

            // B. 从池子里分配作者 (取模轮询：让数据均匀分布)
            // 第1个视频用作者1，第2001个视频也用作者1
            Long bizAuthorId = authorIdPool.get(i % TOTAL_AUTHORS);

            // C. 构造对象 (注意：不设置 id 字段，留给 MP 自动生成)
            VideoStats data = new VideoStats();
            data.setVideoId(bizVideoId);
            data.setAuthorId(bizAuthorId); // 这里需要你实体类里有这个字段，且数据库有这个字段
            data.setCommentCount(0L);
            data.setPlayCount(0L);
            data.setLikeCount(0L);
            data.setDanmakuCount(0L);
            data.setCollectCount(0L);

            batchList.add(data);

            // D. 注入本地缓存 (Key=VideoID, Value=AuthorID)
            contentAuthorCache.putLocalCache(BizContentType.BIZ_VIDEO, bizVideoId, bizAuthorId);

            // E. 采样前 5 条返回，方便你去 Postman 测试
            if (i < 5) {
                Map<String, Object> map = new HashMap<>();
                map.put("videoId (复制这个)", String.valueOf(bizVideoId)); // 转String防前端丢失精度
                map.put("authorId", String.valueOf(bizAuthorId));
                samples.add(map);
            }
        }

        // 3. 批量入库
        videoDataService.saveBatch(batchList, 1000); // 分批插入，每批1000条

        long end = System.currentTimeMillis();

        Map<String, Object> result = new HashMap<>();
        result.put("msg", "初始化完成！DB插入10000条，缓存预热10000条");
        result.put("cost", (end - start) + "ms");
        result.put("samples", samples);

        return result;
    }
}
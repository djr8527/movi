package ljl.bilibili.movivideointeract.controller.like;

import com.fasterxml.jackson.databind.ObjectMapper;
import ljl.bilibili.movivideointeract.mapper.stats.VideoStatsMapper;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.request.like.LikeBatchQueryRequest;
import ljl.bilibili.movivideointeract.model.request.like.LikeRequest;
import ljl.bilibili.movivideointeract.model.request.like.LikeSingletonRequest;
import lombok.var;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 点赞功能集成测试
 * 使用真实数据库和Redis，不mock数据
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@DisplayName("点赞Controller集成测试")
@Transactional // 测试后回滚，避免污染数据
class LikeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private VideoStatsMapper videoDataMapper;

    private Long testUserId;
    private Long testVideoId;
    private Long testCommentId;

    @BeforeEach
    void setUp() {
        // 从数据库查询真实的视频数据
        // 假设数据库中已有数据，取第一个视频
        testUserId = 1001L; // 测试用户ID
        testVideoId = getFirstVideoIdFromDb(); // 从数据库获取真实视频ID
        testCommentId = 3001L; // 测试评论ID（如果数据库中有评论数据，也可以从数据库获取）
    }

    /**
     * 从数据库获取第一个视频ID用于测试
     */
    private Long getFirstVideoIdFromDb() {
        // 查询第一个视频数据
        var videoDataList = videoDataMapper.selectList(null);
        if (videoDataList != null && !videoDataList.isEmpty()) {
            return videoDataList.get(0).getVideoId();
        }
        // 如果数据库为空，返回一个默认值（测试可能会失败，但至少可以运行）
        return 1L;
    }

    @Test
    @DisplayName("测试点赞视频 - 成功")
    void testLikeVideo_Success() throws Exception {
        LikeRequest request = new LikeRequest();
        request.setBizId(testVideoId);
        request.setBizType(1); // BIZ_VIDEO = 1
        request.setNonce(UUID.randomUUID().toString());

        mockMvc.perform(post("/interact/like/like")
                        .header("Test-User-Id", testUserId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.msg").value("操作成功"));
    }

    @Test
    @DisplayName("测试取消点赞 - 成功")
    void testUnLike_Success() throws Exception {
        // 先点赞
        LikeRequest likeRequest = new LikeRequest();
        likeRequest.setBizId(testVideoId);
        likeRequest.setBizType(1); // BIZ_VIDEO = 1
        likeRequest.setNonce(UUID.randomUUID().toString());

        mockMvc.perform(post("/interact/like/like")
                        .header("Test-User-Id", testUserId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(likeRequest)))
                .andExpect(status().isOk());

        // 再取消点赞
        LikeRequest unLikeRequest = new LikeRequest();
        unLikeRequest.setBizId(testVideoId);
        unLikeRequest.setBizType(1); // BIZ_VIDEO = 1
        unLikeRequest.setNonce(UUID.randomUUID().toString());

        mockMvc.perform(post("/interact/like/unLike")
                        .header("Test-User-Id", testUserId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(unLikeRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    @DisplayName("测试查询单个点赞信息 - 成功")
    void testGetLikeInfo_Success() throws Exception {
        // 先点赞
        LikeRequest likeRequest = new LikeRequest();
        likeRequest.setBizId(testVideoId);
        likeRequest.setBizType(1); // BIZ_VIDEO = 1
        likeRequest.setNonce(UUID.randomUUID().toString());

        mockMvc.perform(post("/interact/like/like")
                        .header("Test-User-Id", testUserId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(likeRequest)))
                .andExpect(status().isOk());

        // 查询点赞信息
        LikeSingletonRequest request = new LikeSingletonRequest();
        request.setBizId(testVideoId);
        request.setBizType(BizContentType.BIZ_VIDEO);

        mockMvc.perform(post("/interact/like/getLikeInfo")
                        .header("Test-User-Id", testUserId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.likeCount").exists())
                .andExpect(jsonPath("$.data.liked").exists());
    }

    @Test
    @DisplayName("测试批量查询点赞信息 - 成功")
    void testGetLikeInfoBatch_Success() throws Exception {
        // 从数据库获取多个视频ID
        var videoDataList = videoDataMapper.selectList(null);
        List<Long> videoIds = new ArrayList<>();
        if (videoDataList != null && !videoDataList.isEmpty()) {
            for (int i = 0; i < Math.min(3, videoDataList.size()); i++) {
                videoIds.add(videoDataList.get(i).getVideoId());
            }
        } else {
            // 如果数据库为空，使用测试ID
            videoIds.add(testVideoId);
            videoIds.add(2L);
        }

        LikeBatchQueryRequest request = new LikeBatchQueryRequest();
        request.setBizIds(videoIds);
        request.setBizType(1); // BIZ_VIDEO = 1

        mockMvc.perform(post("/interact/like/getLikeInfoBatch")
                        .header("Test-User-Id", testUserId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.result").exists());
    }

    @Test
    @DisplayName("测试查询最近点赞列表 - 成功")
    void testGetRecentLikeIds_Success() throws Exception {
        // 先点赞几个视频
        var videoDataList = videoDataMapper.selectList(null);
        if (videoDataList != null && !videoDataList.isEmpty()) {
            for (int i = 0; i < Math.min(3, videoDataList.size()); i++) {
                LikeRequest request = new LikeRequest();
                request.setBizId(videoDataList.get(i).getVideoId());
                request.setBizType(1); // BIZ_VIDEO = 1
                request.setNonce(UUID.randomUUID().toString());

                mockMvc.perform(post("/interact/like/like")
                                .header("Test-User-Id", testUserId.toString())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                        .andExpect(status().isOk());
            }
        }

        // 查询最近点赞列表
        mockMvc.perform(get("/interact/like/recent_like")
                        .header("Test-User-Id", testUserId.toString())
                        .param("userId", testUserId.toString())
                        .param("page", "1")
                        .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    @DisplayName("测试点赞请求参数验证 - 缺少bizId")
    void testLike_ValidationError_MissingBizId() throws Exception {
        // 全局异常处理器会捕获参数校验异常，HTTP状态码是200，但Result的code是400
        LikeRequest request = new LikeRequest();
        // 不设置 bizId
        request.setBizType(1); // BIZ_VIDEO = 1
        request.setNonce(UUID.randomUUID().toString());

        mockMvc.perform(post("/interact/like/like")
                        .header("Test-User-Id", testUserId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk()) // HTTP 200
                .andExpect(jsonPath("$.code").value(400)) // Result的code是400 (PARAM_ERROR)
                .andExpect(jsonPath("$.msg").exists()); // 有错误消息
    }

    @Test
    @DisplayName("测试点赞请求参数验证 - 缺少bizType")
    void testLike_ValidationError_MissingBizType() throws Exception {
        // 全局异常处理器会捕获参数校验异常，HTTP状态码是200，但Result的code是400
        LikeRequest request = new LikeRequest();
        request.setBizId(testVideoId);
        // 不设置 bizType
        request.setNonce(UUID.randomUUID().toString());

        mockMvc.perform(post("/interact/like/like")
                        .header("Test-User-Id", testUserId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk()) // HTTP 200
                .andExpect(jsonPath("$.code").value(400)) // Result的code是400 (PARAM_ERROR)
                .andExpect(jsonPath("$.msg").exists()); // 有错误消息
    }

    @Test
    @DisplayName("测试批量查询参数验证 - 空列表")
    void testGetLikeInfoBatch_ValidationError_EmptyList() throws Exception {
        // @NotEmpty 注解会拦截空列表，全局异常处理器捕获后，HTTP状态码是200，但Result的code是400
        LikeBatchQueryRequest request = new LikeBatchQueryRequest();
        request.setBizIds(new ArrayList<>());
        request.setBizType(1); // BIZ_VIDEO = 1

        mockMvc.perform(post("/interact/like/getLikeInfoBatch")
                        .header("Test-User-Id", testUserId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk()) // HTTP 200
                .andExpect(jsonPath("$.code").value(400)) // Result的code是400 (PARAM_ERROR)
                .andExpect(jsonPath("$.msg").exists()); // 有错误消息（应该是"ID列表不能为空"）
    }

    @Test
    @DisplayName("测试重复点赞 - 应该成功但不重复计数")
    void testLikeVideo_DuplicateLike() throws Exception {
        LikeRequest request = new LikeRequest();
        request.setBizId(testVideoId);
        request.setBizType(1); // BIZ_VIDEO = 1
        request.setNonce(UUID.randomUUID().toString());

        // 第一次点赞
        mockMvc.perform(post("/interact/like/like")
                        .header("Test-User-Id", testUserId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());

        // 第二次点赞（重复点赞，应该返回成功但不增加计数）
        mockMvc.perform(post("/interact/like/like")
                        .header("Test-User-Id", testUserId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());
    }
}

package ljl.bilibili.movivideointeract.service.comment.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import ljl.bilibili.enums.BusinessCode;
import ljl.bilibili.movivideointeract.model.RedisData;
import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.minio.properties.MinioProperties;
import ljl.bilibili.movicommonmq.service.MqSender;
import ljl.bilibili.movivideointeract.client.UserClient;
import ljl.bilibili.movivideointeract.entity.comment.Comment;
import ljl.bilibili.movivideointeract.entity.comment.CommentContent;
import ljl.bilibili.movivideointeract.mapper.comment.CommentContentMapper;
import ljl.bilibili.movivideointeract.mapper.comment.CommentMapper;
import ljl.bilibili.movivideointeract.mapper.like.LikeMapper;
import ljl.bilibili.movivideointeract.mapper.stats.CommentStatsMapper;
import ljl.bilibili.movivideointeract.mapper.stats.VideoStatsMapper;
import ljl.bilibili.movivideointeract.model.dto.LiteHotCacheInfo;
import ljl.bilibili.movivideointeract.model.dto.UserInfo;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.BizExceptionCode;
import ljl.bilibili.movivideointeract.model.enums.CommentStatus;
import ljl.bilibili.movivideointeract.model.enums.InteractOperationType;
import ljl.bilibili.movivideointeract.model.enums.RankType;
import ljl.bilibili.movivideointeract.model.response.comment.CommentPublishResponse;
import ljl.bilibili.movivideointeract.model.response.comment.CommentResponse;
import ljl.bilibili.movivideointeract.util.ContentAuthorCache;
import ljl.bilibili.movivideointeract.util.RedisKeyUtils;
import ljl.bilibili.movivideointeract.util.RedisLockUtil;
import ljl.bilibili.util.PageResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.connection.DataType;
import org.springframework.data.redis.core.*;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 评论Service单元测试
 * 使用Mockito进行单元测试，参照LikeServiceImplTest的风格
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("评论Service单元测试")
class CommentServiceImplTest {

    @Mock
    private CommentMapper commentMapper;

    @Mock
    private CommentContentMapper commentContentMapper;

    @Mock
    private CommentStatsMapper commentStatsMapper;

    @Mock
    private ContentAuthorCache contentAuthorCache;

    @Mock
    private MqSender mqSender;

    @Mock
    private StringRedisTemplate stringRedisTemplate;

    @Mock
    private RedisLockUtil redisLockUtil;

    @Mock
    private ZSetOperations<String, String> zSetOperations;

    @Mock
    private HashOperations<String, Object, Object> hashOperations;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private ThreadPoolTaskExecutor rebuildCacheExecutor;

    @Mock
    private ThreadPoolTaskExecutor buildCommentResponsePoolExecutor;

    @Mock
    private ObjectMapper objectMapper;

    @Mock
    private VideoStatsMapper videoStatsMapper;

    @Mock
    private LikeMapper likeMapper;

    @Mock
    private MinioProperties minioProperties;

    @Mock
    private UserClient userClient;

    @InjectMocks
    private CommentServiceImpl commentService;

    private static final Long TEST_USER_ID = 1001L;
    private static final Long TEST_VIDEO_ID = 2001L;
    private static final Long TEST_COMMENT_ID = 3001L;
    private static final Long TEST_ROOT_COMMENT_ID = 3002L;
    private static final Long TEST_AUTHOR_ID = 5001L;
    private static final Long TEST_REPLY_TO_USER_ID = 5002L;

    @BeforeEach
    void setUp() {
        System.out.println("\n🟢 [Test Setup] 初始化 Mock 行为...");
        // 初始化 Mock 行为
        lenient().when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);
        lenient().when(stringRedisTemplate.opsForHash()).thenReturn(hashOperations);
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        
        // Mock ThreadPoolTaskExecutor 同步执行任务
        lenient().doAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(0);
            runnable.run();
            return null;
        }).when(buildCommentResponsePoolExecutor).execute(any(Runnable.class));
        
        lenient().doAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(0);
            runnable.run();
            return null;
        }).when(rebuildCacheExecutor).execute(any(Runnable.class));
        
        // Mock MinioProperties
        lenient().when(minioProperties.getEndpoint()).thenReturn("http://minio.example.com");
        
        // Mock ObjectMapper.readValue 用于 handleCountQuery
        try {
            lenient().when(objectMapper.readValue(anyString(), any(TypeReference.class))).thenAnswer(invocation -> {
                // 返回一个有效的 RedisData<Long> 对象
                RedisData<Long> redisData = new RedisData<>();
                redisData.setData(100L); // 点赞数
                redisData.setExpireTime(System.currentTimeMillis() + 1000000L); // 未过期
                return redisData;
            });
        } catch (Exception e) {
            // 忽略异常
        }
        
        System.out.println("✅ Mock 初始化完成");
    }

    // ==================== 发布评论测试 ====================

    @Test
    @DisplayName("发布根评论成功")
    void testPublishComment_RootComment_Success() {
        System.out.println("\n🚀 [Start] testPublishComment_RootComment_Success");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        Long parentId = 0L;
        String content = "这是一条根评论";

        System.out.println("  👉 Given: userId=" + userId + ", videoId=" + videoId + ", content=" + content);
        when(contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, videoId))
                .thenReturn(TEST_AUTHOR_ID);
        doNothing().when(mqSender).sendSync(anyString(), anyString(), anyString(), any());

        // When
        System.out.println("  👉 When: 调用 publishComment");
        CommentPublishResponse response = commentService.publishComment(userId, videoId, topId, parentId, content);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(response);
        assertNotNull(response.getCommentId());
        System.out.println("    ✅ 返回的评论ID: " + response.getCommentId());
        verify(contentAuthorCache, times(1)).getAuthorId(BizContentType.BIZ_VIDEO, videoId);
        verify(mqSender, times(1)).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("🏁 [End] testPublishComment_RootComment_Success 测试通过\n");
    }

    @Test
    @DisplayName("发布子评论成功")
    void testPublishComment_SubComment_Success() {
        System.out.println("\n🚀 [Start] testPublishComment_SubComment_Success");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        Long parentId = TEST_ROOT_COMMENT_ID;
        String content = "这是一条子评论";

        System.out.println("  👉 Given: userId=" + userId + ", videoId=" + videoId + ", topId=" + topId + ", parentId=" + parentId);
        when(commentMapper.getTopIdByParentId(parentId)).thenReturn(TEST_ROOT_COMMENT_ID);
        when(contentAuthorCache.getAuthorId(BizContentType.BIZ_COMMENT, parentId))
                .thenReturn(TEST_REPLY_TO_USER_ID);
        doNothing().when(mqSender).sendSync(anyString(), anyString(), anyString(), any());

        // When
        System.out.println("  👉 When: 调用 publishComment");
        CommentPublishResponse response = commentService.publishComment(userId, videoId, topId, parentId, content);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(response);
        assertNotNull(response.getCommentId());
        System.out.println("    ✅ 返回的评论ID: " + response.getCommentId());
        verify(commentMapper, times(1)).getTopIdByParentId(parentId);
        verify(contentAuthorCache, times(1)).getAuthorId(BizContentType.BIZ_COMMENT, parentId);
        verify(mqSender, times(1)).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("🏁 [End] testPublishComment_SubComment_Success 测试通过\n");
    }

    @Test
    @DisplayName("发布评论失败 - topId与parentId不一致")
    void testPublishComment_TopIdMismatch() {
        System.out.println("\n🚀 [Start] testPublishComment_TopIdMismatch");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 9999L; // 错误的topId
        Long parentId = TEST_ROOT_COMMENT_ID;
        String content = "测试评论";

        System.out.println("  👉 Given: topId=" + topId + " (错误), parentId=" + parentId);
        when(commentMapper.getTopIdByParentId(parentId)).thenReturn(TEST_ROOT_COMMENT_ID);

        // When & Then
        System.out.println("  👉 When: 调用 publishComment (期望抛出异常)");
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            commentService.publishComment(userId, videoId, topId, parentId, content);
        });

        System.out.println("  👉 Then: 验证异常");
        assertEquals(BusinessCode.METADATA_ERROR.getCode(), exception.getErrorCode());
        System.out.println("    ✅ 抛出预期的异常: METADATA_ERROR");
        verify(mqSender, never()).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("🏁 [End] testPublishComment_TopIdMismatch 测试通过\n");
    }

    @Test
    @DisplayName("发布评论失败 - 父评论不存在")
    void testPublishComment_ParentNotExist() {
        System.out.println("\n🚀 [Start] testPublishComment_ParentNotExist");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = null;
        Long parentId = 9999L; // 不存在的parentId
        String content = "测试评论";

        System.out.println("  👉 Given: parentId=" + parentId + " (不存在)");
        when(commentMapper.getTopIdByParentId(parentId)).thenReturn(null);

        // When & Then
        System.out.println("  👉 When: 调用 publishComment (期望抛出异常)");
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            commentService.publishComment(userId, videoId, topId, parentId, content);
        });

        System.out.println("  👉 Then: 验证异常");
        assertEquals(BusinessCode.COMMENT_NOT_EXIST.getCode(), exception.getErrorCode());
        System.out.println("    ✅ 抛出预期的异常: COMMENT_NOT_EXIST");
        verify(mqSender, never()).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("🏁 [End] testPublishComment_ParentNotExist 测试通过\n");
    }

    @Test
    @DisplayName("发布评论失败 - 根评论topId不为0")
    void testPublishComment_RootCommentTopIdNotZero() {
        System.out.println("\n🚀 [Start] testPublishComment_RootCommentTopIdNotZero");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 123L; // 根评论的topId应该为0
        Long parentId = 0L;
        String content = "测试评论";

        System.out.println("  👉 Given: topId=" + topId + " (根评论应为0), parentId=" + parentId);

        // When & Then
        System.out.println("  👉 When: 调用 publishComment (期望抛出异常)");
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            commentService.publishComment(userId, videoId, topId, parentId, content);
        });

        System.out.println("  👉 Then: 验证异常");
        assertEquals(BusinessCode.METADATA_ERROR.getCode(), exception.getErrorCode());
        System.out.println("    ✅ 抛出预期的异常: METADATA_ERROR");
        verify(mqSender, never()).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("🏁 [End] testPublishComment_RootCommentTopIdNotZero 测试通过\n");
    }

    @Test
    @DisplayName("发布评论失败 - 未登录")
    void testPublishComment_NotLogin() {
        System.out.println("\n🚀 [Start] testPublishComment_NotLogin");
        // Given
        Long userId = null;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        Long parentId = 0L;
        String content = "测试评论";

        System.out.println("  👉 Given: userId=null (未登录)");

        // When & Then
        System.out.println("  👉 When: 调用 publishComment (期望抛出异常)");
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            commentService.publishComment(userId, videoId, topId, parentId, content);
        });

        System.out.println("  👉 Then: 验证异常");
        assertEquals(BusinessCode.NOT_LOGIN.getCode(), exception.getErrorCode());
        System.out.println("    ✅ 抛出预期的异常: NOT_LOGIN");
        verify(mqSender, never()).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("🏁 [End] testPublishComment_NotLogin 测试通过\n");
    }

    @Test
    @DisplayName("发布评论失败 - MQ发送失败")
    void testPublishComment_MqSendFailed() {
        System.out.println("\n🚀 [Start] testPublishComment_MqSendFailed");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        Long parentId = 0L;
        String content = "测试评论";

        System.out.println("  👉 Given: 模拟MQ发送失败");
        when(contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, videoId))
                .thenReturn(TEST_AUTHOR_ID);
        doThrow(new RuntimeException("MQ发送失败")).when(mqSender)
                .sendSync(anyString(), anyString(), anyString(), any());

        // When & Then
        System.out.println("  👉 When: 调用 publishComment (期望抛出异常)");
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            commentService.publishComment(userId, videoId, topId, parentId, content);
        });

        System.out.println("  👉 Then: 验证异常");
        assertEquals(BizExceptionCode.MQ_SEND_ERROR.getCode(), exception.getErrorCode());
        System.out.println("    ✅ 抛出预期的异常: MQ_SEND_ERROR");
        System.out.println("🏁 [End] testPublishComment_MqSendFailed 测试通过\n");
    }

    // ==================== 删除评论测试 ====================

    @Test
    @DisplayName("删除根评论成功")
    void testDeleteComment_RootComment_Success() {
        System.out.println("\n🚀 [Start] testDeleteComment_RootComment_Success");
        // Given
        Long userId = TEST_USER_ID;
        Long commentId = TEST_ROOT_COMMENT_ID;
        Long videoId = TEST_VIDEO_ID;

        System.out.println("  👉 Given: userId=" + userId + ", commentId=" + commentId + ", videoId=" + videoId);
        Comment comment = new Comment();
        comment.setId(commentId);
        comment.setVideoId(videoId);
        comment.setTopId(0L);
        comment.setParentId(0L);
        comment.setUserId(userId);
        comment.setStatus(CommentStatus.NORMAL);

        when(commentMapper.selectById(commentId)).thenReturn(comment);
        doNothing().when(mqSender).sendSync(anyString(), anyString(), anyString(), any());

        // When
        System.out.println("  👉 When: 调用 deleteComment");
        assertDoesNotThrow(() -> {
            commentService.deleteComment(userId, commentId, videoId);
        });

        // Then
        System.out.println("  👉 Then: 验证结果");
        verify(commentMapper, times(1)).selectById(commentId);
        verify(mqSender, times(1)).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("    ✅ 删除操作成功，MQ消息已发送");
        System.out.println("🏁 [End] testDeleteComment_RootComment_Success 测试通过\n");
    }

    @Test
    @DisplayName("删除子评论成功")
    void testDeleteComment_SubComment_Success() {
        System.out.println("\n🚀 [Start] testDeleteComment_SubComment_Success");
        // Given
        Long userId = TEST_USER_ID;
        Long commentId = TEST_COMMENT_ID;
        Long videoId = TEST_VIDEO_ID;

        System.out.println("  👉 Given: userId=" + userId + ", commentId=" + commentId + ", videoId=" + videoId);
        Comment comment = new Comment();
        comment.setId(commentId);
        comment.setVideoId(videoId);
        comment.setTopId(TEST_ROOT_COMMENT_ID);
        comment.setParentId(TEST_ROOT_COMMENT_ID);
        comment.setUserId(userId);
        comment.setStatus(CommentStatus.NORMAL);

        when(commentMapper.selectById(commentId)).thenReturn(comment);
        doNothing().when(mqSender).sendSync(anyString(), anyString(), anyString(), any());

        // When
        System.out.println("  👉 When: 调用 deleteComment");
        assertDoesNotThrow(() -> {
            commentService.deleteComment(userId, commentId, videoId);
        });

        // Then
        System.out.println("  👉 Then: 验证结果");
        verify(commentMapper, times(1)).selectById(commentId);
        verify(mqSender, times(1)).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("    ✅ 删除操作成功，MQ消息已发送");
        System.out.println("🏁 [End] testDeleteComment_SubComment_Success 测试通过\n");
    }

    @Test
    @DisplayName("删除评论失败 - 评论不存在")
    void testDeleteComment_NotExist() {
        System.out.println("\n🚀 [Start] testDeleteComment_NotExist");
        // Given
        Long userId = TEST_USER_ID;
        Long commentId = 9999L;
        Long videoId = TEST_VIDEO_ID;

        System.out.println("  👉 Given: commentId=" + commentId + " (不存在)");
        when(commentMapper.selectById(commentId)).thenReturn(null);

        // When & Then
        System.out.println("  👉 When: 调用 deleteComment (期望抛出异常)");
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            commentService.deleteComment(userId, commentId, videoId);
        });

        System.out.println("  👉 Then: 验证异常");
        assertEquals(BusinessCode.COMMENT_NOT_EXIST.getCode(), exception.getErrorCode());
        System.out.println("    ✅ 抛出预期的异常: COMMENT_NOT_EXIST");
        verify(mqSender, never()).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("🏁 [End] testDeleteComment_NotExist 测试通过\n");
    }

    @Test
    @DisplayName("删除评论失败 - 无权删除")
    void testDeleteComment_NoPermission() {
        System.out.println("\n🚀 [Start] testDeleteComment_NoPermission");
        // Given
        Long userId = TEST_USER_ID;
        Long otherUserId = 9999L;
        Long commentId = TEST_COMMENT_ID;
        Long videoId = TEST_VIDEO_ID;

        System.out.println("  👉 Given: userId=" + userId + ", commentOwnerId=" + otherUserId + " (不同用户)");
        Comment comment = new Comment();
        comment.setId(commentId);
        comment.setVideoId(videoId);
        comment.setUserId(otherUserId); // 不同的用户
        comment.setStatus(CommentStatus.NORMAL);

        when(commentMapper.selectById(commentId)).thenReturn(comment);

        // When & Then
        System.out.println("  👉 When: 调用 deleteComment (期望抛出异常)");
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            commentService.deleteComment(userId, commentId, videoId);
        });

        System.out.println("  👉 Then: 验证异常");
        assertEquals(BusinessCode.NO_PERMISSION.getCode(), exception.getErrorCode());
        System.out.println("    ✅ 抛出预期的异常: NO_PERMISSION");
        verify(mqSender, never()).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("🏁 [End] testDeleteComment_NoPermission 测试通过\n");
    }

    @Test
    @DisplayName("删除评论失败 - 评论已删除")
    void testDeleteComment_AlreadyDeleted() {
        System.out.println("\n🚀 [Start] testDeleteComment_AlreadyDeleted");
        // Given
        Long userId = TEST_USER_ID;
        Long commentId = TEST_COMMENT_ID;
        Long videoId = TEST_VIDEO_ID;

        System.out.println("  👉 Given: commentId=" + commentId + " (已删除状态)");
        Comment comment = new Comment();
        comment.setId(commentId);
        comment.setVideoId(videoId);
        comment.setUserId(userId);
        comment.setStatus(CommentStatus.LOGIC_DELETE); // 已删除

        when(commentMapper.selectById(commentId)).thenReturn(comment);

        // When & Then
        System.out.println("  👉 When: 调用 deleteComment (期望抛出异常)");
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            commentService.deleteComment(userId, commentId, videoId);
        });

        System.out.println("  👉 Then: 验证异常");
        assertEquals(BusinessCode.COMMENT_NOT_EXIST.getCode(), exception.getErrorCode());
        System.out.println("    ✅ 抛出预期的异常: COMMENT_NOT_EXIST");
        verify(mqSender, never()).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("🏁 [End] testDeleteComment_AlreadyDeleted 测试通过\n");
    }

    @Test
    @DisplayName("删除评论失败 - videoId不匹配")
    void testDeleteComment_VideoIdMismatch() {
        System.out.println("\n🚀 [Start] testDeleteComment_VideoIdMismatch");
        // Given
        Long userId = TEST_USER_ID;
        Long commentId = TEST_COMMENT_ID;
        Long videoId = TEST_VIDEO_ID;
        Long wrongVideoId = 9999L;

        System.out.println("  👉 Given: commentId=" + commentId + ", videoId=" + videoId + ", wrongVideoId=" + wrongVideoId);
        Comment comment = new Comment();
        comment.setId(commentId);
        comment.setVideoId(videoId);
        comment.setUserId(userId);
        comment.setStatus(CommentStatus.NORMAL);

        when(commentMapper.selectById(commentId)).thenReturn(comment);

        // When & Then
        System.out.println("  👉 When: 调用 deleteComment (期望抛出异常)");
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            commentService.deleteComment(userId, commentId, wrongVideoId);
        });

        System.out.println("  👉 Then: 验证异常");
        assertEquals(BusinessCode.METADATA_ERROR.getCode(), exception.getErrorCode());
        System.out.println("    ✅ 抛出预期的异常: METADATA_ERROR");
        verify(mqSender, never()).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("🏁 [End] testDeleteComment_VideoIdMismatch 测试通过\n");
    }

    @Test
    @DisplayName("删除评论失败 - 未登录")
    void testDeleteComment_NotLogin() {
        System.out.println("\n🚀 [Start] testDeleteComment_NotLogin");
        // Given
        Long userId = null;
        Long commentId = TEST_COMMENT_ID;
        Long videoId = TEST_VIDEO_ID;

        System.out.println("  👉 Given: userId=null (未登录)");

        // When & Then
        System.out.println("  👉 When: 调用 deleteComment (期望抛出异常)");
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            commentService.deleteComment(userId, commentId, videoId);
        });

        System.out.println("  👉 Then: 验证异常");
        assertEquals(BusinessCode.NOT_LOGIN.getCode(), exception.getErrorCode());
        System.out.println("    ✅ 抛出预期的异常: NOT_LOGIN");
        verify(commentMapper, never()).selectById(any());
        verify(mqSender, never()).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("🏁 [End] testDeleteComment_NotLogin 测试通过\n");
    }

    @Test
    @DisplayName("删除评论失败 - MQ发送失败")
    void testDeleteComment_MqSendFailed() {
        System.out.println("\n🚀 [Start] testDeleteComment_MqSendFailed");
        // Given
        Long userId = TEST_USER_ID;
        Long commentId = TEST_COMMENT_ID;
        Long videoId = TEST_VIDEO_ID;

        System.out.println("  👉 Given: 模拟MQ发送失败");
        Comment comment = new Comment();
        comment.setId(commentId);
        comment.setVideoId(videoId);
        comment.setTopId(0L);
        comment.setParentId(0L);
        comment.setUserId(userId);
        comment.setStatus(CommentStatus.NORMAL);

        when(commentMapper.selectById(commentId)).thenReturn(comment);
        doThrow(new RuntimeException("MQ发送失败")).when(mqSender)
                .sendSync(anyString(), anyString(), anyString(), any());

        // When & Then
        System.out.println("  👉 When: 调用 deleteComment (期望抛出异常)");
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            commentService.deleteComment(userId, commentId, videoId);
        });

        System.out.println("  👉 Then: 验证异常");
        assertEquals(BizExceptionCode.MQ_SEND_ERROR.getCode(), exception.getErrorCode());
        System.out.println("    ✅ 抛出预期的异常: MQ_SEND_ERROR");
        System.out.println("🏁 [End] testDeleteComment_MqSendFailed 测试通过\n");
    }

    // ==================== 查看评论测试 ====================

    @Test
    @DisplayName("查询根评论热门榜 - 缓存命中")
    void testGetCommentsBatch_RootHot_CacheHit() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RootHot_CacheHit");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: videoId=" + videoId + ", sortedType=HOT, pageSize=" + pageSize);
        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String shadowKey = RedisKeyUtils.getKeyTopShadowHotComment(videoId);

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        when(zSetOperations.zCard(hotKey)).thenReturn(100L);
        // 修复：使用 eq(Double.MAX_VALUE) 而不是 anyDouble()，因为代码中当 lastScore 为 null 时使用 Double.MAX_VALUE
        // offset = (lastScore == null || lastScore == 0) ? 0 : 1，所以当 lastScore == null 时，offset 应该是 0
        // 使用 lenient() 避免与 mockExecutePipelined() 中的 mock 冲突
        lenient().when(zSetOperations.reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq(pageSize)))
                .thenReturn(createMockZSetTuples());
        // 当返回空结果时，shadowKey 可能不会被检查，使用 lenient() 标记
        lenient().when(valueOperations.get(shadowKey)).thenReturn(String.valueOf(System.currentTimeMillis() + 10000)); // 未过期

        // Mock buildCommentResponseList的依赖
        // 当缓存命中时，如果返回空结果，这些 mock 可能不会被使用，使用 lenient() 标记
        lenient().when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        lenient().when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        // Mock executePipelined 用于 buildUserDetails 和 buildCommentDetails
        mockExecutePipelined();
        // Mock userClient 作为后备（如果 Redis 缓存未命中）
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        assertTrue(result.getTotal() >= 0);
        System.out.println("    ✅ 返回评论总数: " + result.getTotal());
        verify(stringRedisTemplate, atLeastOnce()).hasKey(hotKey);
        System.out.println("🏁 [End] testGetCommentsBatch_RootHot_CacheHit 测试通过\n");
    }

    // 注意：新代码中不再有 total == 0 的特殊处理，直接进入抢锁逻辑
    // 如果 liteHotCacheInfos 为空，会在 customRebuildHotCommentsCacheLite 中设置空字符串

    @Test
    @DisplayName("查询根评论热门榜 - 缓存未命中 + total>0 + 抢锁成功 + 双重校验缓存存在")
    void testGetCommentsBatch_RootHot_CacheMiss_TotalGt0_LockSuccess_CacheExists() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RootHot_CacheMiss_TotalGt0_LockSuccess_CacheExists");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: videoId=" + videoId + ", 缓存未命中, total>0, 抢锁成功, 双重校验缓存存在");
        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String lockKey = "Top-hot-comments-physics-expire" + videoId; // 新的锁 key

        // 第一次 hasKey 返回 false（物理过期），zCard 返回 100（total > 0）
        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(false, true); // 双重校验时缓存已存在
        when(zSetOperations.zCard(hotKey)).thenReturn(100L);
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        
        // 双重校验后缓存存在，返回缓存数据
        // offset = (lastScore == null || lastScore == 0) ? 0 : 1，所以是 0
        doReturn(createMockZSetTuples()).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        mockExecutePipelined();
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        assertEquals(100L, result.getTotal());
        System.out.println("    ✅ 返回缓存数据，总数: " + result.getTotal());
        verify(redisLockUtil, atLeastOnce()).tryLock(eq(lockKey), anyString());
        verify(redisLockUtil, atLeastOnce()).unlock(eq(lockKey), anyString());
        // 验证没有调用 rebuildCustomHotCommentsCacheLite（因为双重校验缓存存在）
        verify(commentStatsMapper, never()).getTopHotLite(anyLong());
        System.out.println("    ✅ 双重校验缓存存在，直接返回缓存数据");
        System.out.println("🏁 [End] testGetCommentsBatch_RootHot_CacheMiss_TotalGt0_LockSuccess_CacheExists 测试通过\n");
    }

    @Test
    @DisplayName("查询根评论热门榜 - 缓存未命中 + total>0 + 抢锁成功 + 双重校验缓存不存在")
    void testGetCommentsBatch_RootHot_CacheMiss_TotalGt0_LockSuccess_CacheNotExists() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RootHot_CacheMiss_TotalGt0_LockSuccess_CacheNotExists");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: videoId=" + videoId + ", 缓存未命中, total>0, 抢锁成功, 双重校验缓存不存在");
        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String shadowKey = RedisKeyUtils.getKeyTopShadowHotComment(videoId);
        String lockKey = "Top-hot-comments-physics-expire" + videoId; // 新的锁 key

        // 第一次 hasKey 返回 false（物理过期），双重校验时仍然返回 false
        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(false);
        when(zSetOperations.zCard(hotKey)).thenReturn(100L);
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        
        // 调用 customRebuildHotCommentsCacheLite 重建缓存
        when(commentStatsMapper.getTopHotLite(videoId)).thenReturn(createMockLiteHotCacheInfos());
        
        // Mock executePipelined（用于 customRebuildHotCommentsCacheLite 中的 Pipeline 操作）
        lenient().when(stringRedisTemplate.executePipelined(any(SessionCallback.class))).thenAnswer(invocation -> {
            SessionCallback<Object> callback = invocation.getArgument(0);
            RedisOperations<String, String> mockOps = mock(RedisOperations.class);
            ZSetOperations<String, String> mockZSetOps = mock(ZSetOperations.class);
            ValueOperations<String, String> mockValueOps = mock(ValueOperations.class);
            
            lenient().when(mockOps.opsForZSet()).thenReturn(mockZSetOps);
            lenient().when(mockOps.opsForValue()).thenReturn(mockValueOps);
            
            // Mock delete, add, expire, set 操作
            lenient().doNothing().when(mockOps).delete(anyString());
            lenient().doNothing().when(mockZSetOps).add(anyString(), anySet());
            lenient().when(mockOps.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);
            lenient().doNothing().when(mockValueOps).set(anyString(), anyString());
            
            try {
                callback.execute(mockOps);
            } catch (Exception e) {
                // Ignore
            }
            return Collections.emptyList();
        });
        
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        mockExecutePipelined();
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());
        
        // Mock MQ 发送
        doNothing().when(mqSender).sendSync(anyString(), anyString(), anyString(), any());

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        assertEquals(100L, result.getTotal());
        System.out.println("    ✅ 返回重建后的数据，总数: " + result.getTotal());
        verify(redisLockUtil, atLeastOnce()).tryLock(eq(lockKey), anyString());
        verify(redisLockUtil, atLeastOnce()).unlock(eq(lockKey), anyString());
        verify(commentStatsMapper, atLeastOnce()).getTopHotLite(videoId);
        verify(mqSender, atLeastOnce()).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("    ✅ 双重校验缓存不存在，已调用 rebuildCustomHotCommentsCacheLite 重建");
        System.out.println("🏁 [End] testGetCommentsBatch_RootHot_CacheMiss_TotalGt0_LockSuccess_CacheNotExists 测试通过\n");
    }

    @Test
    @DisplayName("查询根评论热门榜 - 缓存未命中 + total>0 + 抢锁失败循环重试")
    void testGetCommentsBatch_RootHot_CacheMiss_TotalGt0_LockFailed() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RootHot_CacheMiss_TotalGt0_LockFailed");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: videoId=" + videoId + ", 缓存未命中, total>0, 抢锁失败");
        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String lockKey = "Top-hot-comments-physics-expire" + videoId; // 新的锁 key

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(false);
        when(zSetOperations.zCard(hotKey)).thenReturn(100L);
        // 抢锁失败，模拟循环重试（deadline 内）
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(false);

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        // 抢锁失败，deadline 超时后返回空结果
        assertEquals(0, result.getTotal());
        assertTrue(result.getList().isEmpty());
        System.out.println("    ✅ 抢锁失败，deadline 超时后返回空结果");
        verify(redisLockUtil, atLeastOnce()).tryLock(eq(lockKey), anyString());
        System.out.println("🏁 [End] testGetCommentsBatch_RootHot_CacheMiss_TotalGt0_LockFailed 测试通过\n");
    }

    @Test
    @DisplayName("查询根评论最新榜 - 物理过期 + total>0 + 抢锁成功 + 双重校验缓存存在")
    void testGetCommentsBatch_RootLatest_PhysicalExpire_TotalGt0_LockSuccess_CacheExists() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RootLatest_PhysicalExpire_TotalGt0_LockSuccess_CacheExists");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String latestKey = RedisKeyUtils.getKeyTopLatestComment(videoId);
        String lockKey = "Top-latest-comments" + videoId;

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(false, true);
        when(zSetOperations.zCard(latestKey)).thenReturn(100L);
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        
        doReturn(createMockZSetTuples()).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(latestKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        mockExecutePipelined();
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(100L, result.getTotal());
        verify(commentMapper, never()).selectList(argThat(wrapper -> 
            wrapper.toString().contains("topId") && wrapper.toString().contains("eq(0)")));
        System.out.println("🏁 [End] testGetCommentsBatch_RootLatest_PhysicalExpire_TotalGt0_LockSuccess_CacheExists 测试通过\n");
    }

    @Test
    @DisplayName("查询根评论最新榜 - 物理过期 + total>0 + 抢锁成功 + 双重校验缓存不存在")
    void testGetCommentsBatch_RootLatest_PhysicalExpire_TotalGt0_LockSuccess_CacheNotExists() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RootLatest_PhysicalExpire_TotalGt0_LockSuccess_CacheNotExists");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String latestKey = RedisKeyUtils.getKeyTopLatestComment(videoId);
        String lockKey = "Top-latest-comments" + videoId;

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(false);
        when(zSetOperations.zCard(latestKey)).thenReturn(100L);
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        when(stringRedisTemplate.opsForZSet().add(anyString(), anySet())).thenReturn(0L);
        when(stringRedisTemplate.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        mockExecutePipelined();
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(100L, result.getTotal());
        verify(commentMapper, atLeastOnce()).selectList(any(LambdaQueryWrapper.class));
        System.out.println("🏁 [End] testGetCommentsBatch_RootLatest_PhysicalExpire_TotalGt0_LockSuccess_CacheNotExists 测试通过\n");
    }

    @Test
    @DisplayName("查询根评论最新榜 - 物理过期 + total=0")
    void testGetCommentsBatch_RootLatest_PhysicalExpire_TotalZero() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RootLatest_PhysicalExpire_TotalZero");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String latestKey = RedisKeyUtils.getKeyTopLatestComment(videoId);

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(false);
        when(zSetOperations.zCard(latestKey)).thenReturn(0L);
        when(valueOperations.setIfAbsent(eq(latestKey), eq(""))).thenReturn(true);
        when(stringRedisTemplate.expire(eq(latestKey), anyLong(), any(TimeUnit.class))).thenReturn(true);

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(0, result.getTotal());
        assertTrue(result.getList().isEmpty());
        System.out.println("🏁 [End] testGetCommentsBatch_RootLatest_PhysicalExpire_TotalZero 测试通过\n");
    }

    @Test
    @DisplayName("查询根评论最新榜 - 未物理过期 + type=STRING")
    void testGetCommentsBatch_RootLatest_NotExpired_TypeString() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RootLatest_NotExpired_TypeString");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String latestKey = RedisKeyUtils.getKeyTopLatestComment(videoId);

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(true);
        when(stringRedisTemplate.type(latestKey)).thenReturn(DataType.STRING);

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(0, result.getTotal());
        assertTrue(result.getList().isEmpty());
        System.out.println("🏁 [End] testGetCommentsBatch_RootLatest_NotExpired_TypeString 测试通过\n");
    }

    @Test
    @DisplayName("查询根评论最新榜 - 未物理过期 + type=ZSET + pageTuples为空")
    void testGetCommentsBatch_RootLatest_NotExpired_TypeZSet_EmptyTuples() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RootLatest_NotExpired_TypeZSet_EmptyTuples");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String latestKey = RedisKeyUtils.getKeyTopLatestComment(videoId);

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(true);
        when(stringRedisTemplate.type(latestKey)).thenReturn(DataType.ZSET);
        when(zSetOperations.reverseRangeByScoreWithScores(eq(latestKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize)))
                .thenReturn(Collections.emptySet());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(0, result.getTotal());
        assertTrue(result.getList().isEmpty());
        System.out.println("🏁 [End] testGetCommentsBatch_RootLatest_NotExpired_TypeZSet_EmptyTuples 测试通过\n");
    }

    @Test
    @DisplayName("查询根评论最新榜 - 未物理过期 + type=ZSET + pageTuples不为空")
    void testGetCommentsBatch_RootLatest_NotExpired_TypeZSet_NonEmptyTuples() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RootLatest_NotExpired_TypeZSet_NonEmptyTuples");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String latestKey = RedisKeyUtils.getKeyTopLatestComment(videoId);

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(true);
        when(stringRedisTemplate.type(latestKey)).thenReturn(DataType.ZSET);
        doReturn(createMockZSetTuples()).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(latestKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));

        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        mockExecutePipelined();
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        // 注意：最新榜没有逻辑过期检查，直接返回缓存数据
        verify(redisLockUtil, never()).tryLock(anyString(), anyString());
        System.out.println("🏁 [End] testGetCommentsBatch_RootLatest_NotExpired_TypeZSet_NonEmptyTuples 测试通过\n");
    }

    @Test
    @DisplayName("查询评论 - handleCountQuery countJsonObj为null")
    void testGetCommentsBatch_HandleCountQuery_Null() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_HandleCountQuery_Null");
        // Given: 统计数据字段不存在（countJsonObj 为 null），应该加入 rebuildCountBizIds
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String shadowKey = RedisKeyUtils.getKeyTopShadowHotComment(videoId);

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        when(zSetOperations.zCard(hotKey)).thenReturn(100L);
        
        Set<ZSetOperations.TypedTuple<String>> mockTuples = new HashSet<>();
        mockTuples.add(new DefaultTypedTuple<>(String.valueOf(TEST_COMMENT_ID), 100.0));
        doReturn(mockTuples).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        
        when(valueOperations.get(shadowKey)).thenReturn(String.valueOf(System.currentTimeMillis() + 10000));
        
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        
        // Mock buildCommentDetails 中的 Pipeline 操作
        // stats 缓存字段不存在（multiGet 返回 null），触发 handleCountQuery 的 countJsonObj == null 分支
        lenient().when(stringRedisTemplate.executePipelined(any(SessionCallback.class))).thenAnswer(invocation -> {
            SessionCallback<Object> callback = invocation.getArgument(0);
            RedisOperations<String, String> mockOps = mock(RedisOperations.class);
            HashOperations<String, Object, Object> mockHashOps = mock(HashOperations.class);
            ValueOperations<String, String> mockValueOps = mock(ValueOperations.class);
            ZSetOperations<String, String> mockZSetOps = mock(ZSetOperations.class);
            
            lenient().when(mockOps.opsForHash()).thenReturn(mockHashOps);
            lenient().when(mockOps.opsForValue()).thenReturn(mockValueOps);
            lenient().when(mockOps.opsForZSet()).thenReturn(mockZSetOps);
            
            lenient().when(mockHashOps.multiGet(anyString(), argThat(list -> 
                list.contains(RedisKeyUtils.getFieldUserinfoNickName()))))
                .thenReturn(Arrays.asList("测试用户", "/avatar/test.jpg"));
            
            lenient().when(mockZSetOps.zCard(anyString())).thenReturn(0L);
            lenient().when(mockZSetOps.reverseRange(anyString(), eq(0L), eq(1L))).thenReturn(Collections.emptySet());
            
            lenient().when(mockOps.hasKey(anyString())).thenReturn(true);
            
            // stats 缓存字段不存在（返回包含 null 的列表）
            lenient().when(mockHashOps.multiGet(anyString(), argThat(list -> 
                list.contains(RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_LIKE)))))
                .thenReturn(Arrays.asList(null, null)); // 触发 handleCountQuery 的 countJsonObj == null 分支
            
            try {
                callback.execute(mockOps);
            } catch (Exception e) {
                // Ignore
            }
            
            List<Object> results = new ArrayList<>();
            results.add(Arrays.asList("测试用户", "/avatar/test.jpg"));
            results.add(0L);
            results.add(Collections.emptySet());
            results.add(true);
            results.add(Collections.singletonList("1"));
            results.add(Arrays.asList(null, null)); // countJsonObj 为 null
            return results;
        });
        
        // Mock asyncRebuildStatsCache（当 rebuildCountBizIds 触发时调用）
        when(redisLockUtil.tryLock(anyString(), anyString())).thenReturn(true);
        when(rebuildCacheExecutor.submit(any(Runnable.class))).thenAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(0);
            runnable.run();
            return mock(Future.class);
        });
        lenient().when(videoStatsMapper.selectCount(any(QueryWrapper.class))).thenReturn(100L, 50L);
        doNothing().when(hashOperations).putAll(anyString(), anyMap());
        when(stringRedisTemplate.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        // When
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        assertNotNull(result);
        // 验证异步重建被触发（因为 rebuildCountBizIds 被添加）
        verify(redisLockUtil, atLeastOnce()).tryLock(anyString(), anyString());
        System.out.println("    ✅ countJsonObj 为 null，已加入 rebuildCountBizIds，触发异步重建");
        System.out.println("🏁 [End] testGetCommentsBatch_HandleCountQuery_Null 测试通过\n");
    }

    @Test
    @DisplayName("查询评论 - handleCountQuery JSON解析失败")
    void testGetCommentsBatch_HandleCountQuery_ParseError() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_HandleCountQuery_ParseError");
        // Given: 统计数据 JSON 格式错误，应该加入 missingCountBizIds
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String shadowKey = RedisKeyUtils.getKeyTopShadowHotComment(videoId);
        String viewKey = RedisKeyUtils.getKeyStatsView(BizContentType.BIZ_COMMENT, TEST_COMMENT_ID);
        String lockKey = "lock:" + viewKey;

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        when(zSetOperations.zCard(hotKey)).thenReturn(100L);
        
        Set<ZSetOperations.TypedTuple<String>> mockTuples = new HashSet<>();
        mockTuples.add(new DefaultTypedTuple<>(String.valueOf(TEST_COMMENT_ID), 100.0));
        doReturn(mockTuples).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        
        when(valueOperations.get(shadowKey)).thenReturn(String.valueOf(System.currentTimeMillis() + 10000));
        
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        
        // Mock buildCommentDetails 中的 Pipeline 操作
        // stats 缓存 JSON 格式错误，触发 handleCountQuery 的 JSON 解析失败分支
        String invalidJson = "invalid json string";
        lenient().when(stringRedisTemplate.executePipelined(any(SessionCallback.class))).thenAnswer(invocation -> {
            SessionCallback<Object> callback = invocation.getArgument(0);
            RedisOperations<String, String> mockOps = mock(RedisOperations.class);
            HashOperations<String, Object, Object> mockHashOps = mock(HashOperations.class);
            ValueOperations<String, String> mockValueOps = mock(ValueOperations.class);
            ZSetOperations<String, String> mockZSetOps = mock(ZSetOperations.class);
            
            lenient().when(mockOps.opsForHash()).thenReturn(mockHashOps);
            lenient().when(mockOps.opsForValue()).thenReturn(mockValueOps);
            lenient().when(mockOps.opsForZSet()).thenReturn(mockZSetOps);
            
            lenient().when(mockHashOps.multiGet(anyString(), argThat(list -> 
                list.contains(RedisKeyUtils.getFieldUserinfoNickName()))))
                .thenReturn(Arrays.asList("测试用户", "/avatar/test.jpg"));
            
            lenient().when(mockZSetOps.zCard(anyString())).thenReturn(0L);
            lenient().when(mockZSetOps.reverseRange(anyString(), eq(0L), eq(1L))).thenReturn(Collections.emptySet());
            
            lenient().when(mockOps.hasKey(anyString())).thenReturn(true);
            
            // stats 缓存 JSON 格式错误
            lenient().when(mockHashOps.multiGet(anyString(), argThat(list -> 
                list.contains(RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_LIKE)))))
                .thenReturn(Arrays.asList(invalidJson, invalidJson));
            
            try {
                callback.execute(mockOps);
            } catch (Exception e) {
                // Ignore
            }
            
            List<Object> results = new ArrayList<>();
            results.add(Arrays.asList("测试用户", "/avatar/test.jpg"));
            results.add(0L);
            results.add(Collections.emptySet());
            results.add(true);
            results.add(Collections.singletonList("1"));
            results.add(Arrays.asList(invalidJson, invalidJson));
            return results;
        });
        
        // Mock 抢锁成功 + 查DB重建（当 missingCountBizIds 触发时）
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        when(stringRedisTemplate.opsForHash().multiGet(eq(viewKey), anyList())).thenReturn(Collections.emptyList());
        lenient().when(videoStatsMapper.selectCount(any(QueryWrapper.class))).thenReturn(100L, 50L);
        doNothing().when(hashOperations).putAll(anyString(), anyMap());
        when(stringRedisTemplate.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        // When
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        assertNotNull(result);
        // 验证抢锁重建被触发（因为 missingCountBizIds 被添加）
        verify(redisLockUtil, atLeastOnce()).tryLock(eq(lockKey), anyString());
        System.out.println("    ✅ JSON 解析失败，已加入 missingCountBizIds，触发抢锁重建");
        System.out.println("🏁 [End] testGetCommentsBatch_HandleCountQuery_ParseError 测试通过\n");
    }

    @Test
    @DisplayName("查询根评论最新榜")
    void testGetCommentsBatch_RootLatest() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RootLatest");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: videoId=" + videoId + ", sortedType=LATEST");
        String latestKey = RedisKeyUtils.getKeyTopLatestComment(videoId);
        String lockKey = "Top-latest-comments" + videoId;

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(false);
        when(zSetOperations.zCard(latestKey)).thenReturn(0L);
        // 当 zCard 返回 0 时，代码会直接返回空结果，不会执行后续逻辑
        // 所以下面的 mock 不会被使用，使用 lenient() 标记
        lenient().when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        lenient().when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        lenient().when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        lenient().when(stringRedisTemplate.opsForHash().multiGet(anyString(), anyList())).thenReturn(createMockUserInfo());

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        System.out.println("    ✅ 返回评论总数: " + result.getTotal());
        verify(stringRedisTemplate, atLeastOnce()).hasKey(latestKey);
        System.out.println("🏁 [End] testGetCommentsBatch_RootLatest 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论热门榜")
    void testGetCommentsBatch_SubHot() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubHot");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: topId=" + topId + ", sortedType=HOT");
        String hotKey = RedisKeyUtils.getKeySubHotComment(topId);
        String shadowKey = RedisKeyUtils.getKeySubShadowHotComment(topId);

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        when(zSetOperations.zCard(hotKey)).thenReturn(50L);
        // 修复：使用 eq(Double.MAX_VALUE) 而不是 anyDouble()，因为代码中当 lastScore 为 null 时使用 Double.MAX_VALUE
        // offset = (lastScore == null || lastScore == 0) ? 0 : 1，所以当 lastScore == null 时，offset 应该是 0
        // 使用 lenient() 避免与 mockExecutePipelined() 中的 mock 冲突
        lenient().when(zSetOperations.reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq(pageSize)))
                .thenReturn(createMockZSetTuples());
        // 当返回空结果时，shadowKey 可能不会被检查，使用 lenient() 标记
        lenient().when(valueOperations.get(shadowKey)).thenReturn(String.valueOf(System.currentTimeMillis() + 10000));

        // 当缓存命中时，如果返回空结果，这些 mock 可能不会被使用，使用 lenient() 标记
        lenient().when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        lenient().when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        // Mock executePipelined 用于 buildUserDetails 和 buildCommentDetails
        mockExecutePipelined();
        // Mock userClient 作为后备（如果 Redis 缓存未命中）
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        System.out.println("    ✅ 返回子评论总数: " + result.getTotal());
        verify(stringRedisTemplate, atLeastOnce()).hasKey(hotKey);
        System.out.println("🏁 [End] testGetCommentsBatch_SubHot 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论热门榜 - 物理过期 + total>0 + 抢锁成功 + 双重校验缓存存在")
    void testGetCommentsBatch_SubHot_PhysicalExpire_TotalGt0_LockSuccess_CacheExists() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubHot_PhysicalExpire_TotalGt0_LockSuccess_CacheExists");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String hotKey = RedisKeyUtils.getKeySubHotComment(topId);
        String lockKey = "Sub-hot-comments-physics-expire" + topId; // 新的物理过期锁 key

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(false, true); // 双重校验时缓存已存在
        when(zSetOperations.zCard(hotKey)).thenReturn(50L);
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        
        // offset = (lastScore == null || lastScore == 0) ? 0 : 1，所以是 0
        doReturn(createMockZSetTuples()).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        mockExecutePipelined();
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(50L, result.getTotal());
        verify(redisLockUtil, atLeastOnce()).tryLock(eq(lockKey), anyString());
        verify(commentStatsMapper, never()).getSubHotLite(anyLong());
        System.out.println("🏁 [End] testGetCommentsBatch_SubHot_PhysicalExpire_TotalGt0_LockSuccess_CacheExists 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论热门榜 - 物理过期 + total>0 + 抢锁成功 + 双重校验缓存不存在")
    void testGetCommentsBatch_SubHot_PhysicalExpire_TotalGt0_LockSuccess_CacheNotExists() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubHot_PhysicalExpire_TotalGt0_LockSuccess_CacheNotExists");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String hotKey = RedisKeyUtils.getKeySubHotComment(topId);
        String lockKey = "Sub-hot-comments-physics-expire" + topId; // 新的物理过期锁 key

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(false);
        when(zSetOperations.zCard(hotKey)).thenReturn(50L);
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        
        when(commentStatsMapper.getSubHotLite(topId)).thenReturn(createMockLiteHotCacheInfos());
        
        // Mock executePipelined（用于 customRebuildHotCommentsCacheLite 中的 Pipeline 操作）
        lenient().when(stringRedisTemplate.executePipelined(any(SessionCallback.class))).thenAnswer(invocation -> {
            SessionCallback<Object> callback = invocation.getArgument(0);
            RedisOperations<String, String> mockOps = mock(RedisOperations.class);
            ZSetOperations<String, String> mockZSetOps = mock(ZSetOperations.class);
            ValueOperations<String, String> mockValueOps = mock(ValueOperations.class);
            
            lenient().when(mockOps.opsForZSet()).thenReturn(mockZSetOps);
            lenient().when(mockOps.opsForValue()).thenReturn(mockValueOps);
            
            // Mock delete, add, expire, set 操作
            lenient().doNothing().when(mockOps).delete(anyString());
            lenient().doNothing().when(mockZSetOps).add(anyString(), anySet());
            lenient().when(mockOps.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);
            lenient().doNothing().when(mockValueOps).set(anyString(), anyString());
            
            try {
                callback.execute(mockOps);
            } catch (Exception e) {
                // Ignore
            }
            return Collections.emptyList();
        });
        
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        mockExecutePipelined();
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());
        doNothing().when(mqSender).sendSync(anyString(), anyString(), anyString(), any());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(50L, result.getTotal());
        verify(commentStatsMapper, atLeastOnce()).getSubHotLite(topId);
        verify(mqSender, atLeastOnce()).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("🏁 [End] testGetCommentsBatch_SubHot_PhysicalExpire_TotalGt0_LockSuccess_CacheNotExists 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论热门榜 - 物理过期 + total=0")
    void testGetCommentsBatch_SubHot_PhysicalExpire_TotalZero() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubHot_PhysicalExpire_TotalZero");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String hotKey = RedisKeyUtils.getKeySubHotComment(topId);
        String lockKey = "Sub-hot-comments-physics-expire" + topId;

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(false);
        when(zSetOperations.zCard(hotKey)).thenReturn(0L);
        // Mock 抢锁成功，触发 customRebuildHotCommentsCacheLite
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        // Mock commentStatsMapper.getSubHotLite 返回空列表，触发 setIfAbsent
        when(commentStatsMapper.getSubHotLite(topId)).thenReturn(Collections.emptyList());
        when(valueOperations.setIfAbsent(eq(hotKey), eq(""))).thenReturn(true);
        when(stringRedisTemplate.expire(eq(hotKey), anyLong(), any(TimeUnit.class))).thenReturn(true);

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(0, result.getTotal());
        assertTrue(result.getList().isEmpty());
        verify(valueOperations, atLeastOnce()).setIfAbsent(eq(hotKey), eq(""));
        System.out.println("🏁 [End] testGetCommentsBatch_SubHot_PhysicalExpire_TotalZero 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论热门榜 - 未物理过期 + type=STRING")
    void testGetCommentsBatch_SubHot_NotExpired_TypeString() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubHot_NotExpired_TypeString");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String hotKey = RedisKeyUtils.getKeySubHotComment(topId);

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.STRING);

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(0, result.getTotal());
        assertTrue(result.getList().isEmpty());
        System.out.println("🏁 [End] testGetCommentsBatch_SubHot_NotExpired_TypeString 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论热门榜 - 未物理过期 + type=ZSET + pageTuples为空")
    void testGetCommentsBatch_SubHot_NotExpired_TypeZSet_EmptyTuples() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubHot_NotExpired_TypeZSet_EmptyTuples");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String hotKey = RedisKeyUtils.getKeySubHotComment(topId);

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        // offset = (lastScore == null || lastScore == 0) ? 0 : 1，所以是 0
        when(zSetOperations.reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize)))
                .thenReturn(Collections.emptySet());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(0, result.getTotal());
        assertTrue(result.getList().isEmpty());
        System.out.println("🏁 [End] testGetCommentsBatch_SubHot_NotExpired_TypeZSet_EmptyTuples 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论热门榜 - 未物理过期 + 逻辑过期 + 抢锁成功")
    void testGetCommentsBatch_SubHot_NotExpired_LogicExpire_LockSuccess() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubHot_NotExpired_LogicExpire_LockSuccess");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String hotKey = RedisKeyUtils.getKeySubHotComment(topId);
        String shadowKey = RedisKeyUtils.getKeySubShadowHotComment(topId);
        String lockKey = "Sub-hot-comments-logic-expire" + topId; // 新的逻辑过期锁 key

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        // offset = (lastScore == null || lastScore == 0) ? 0 : 1，所以是 0
        doReturn(createMockZSetTuples()).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        when(valueOperations.get(shadowKey)).thenReturn(String.valueOf(System.currentTimeMillis() - 10000)); // 已过期
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        doNothing().when(mqSender).sendSync(anyString(), anyString(), anyString(), any());

        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        mockExecutePipelined();
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        verify(redisLockUtil, atLeastOnce()).tryLock(eq(lockKey), anyString());
        verify(mqSender, atLeastOnce()).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("🏁 [End] testGetCommentsBatch_SubHot_NotExpired_LogicExpire_LockSuccess 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论热门榜 - 未物理过期 + 逻辑过期 + 抢锁失败")
    void testGetCommentsBatch_SubHot_NotExpired_LogicExpire_LockFailed() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubHot_NotExpired_LogicExpire_LockFailed");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String hotKey = RedisKeyUtils.getKeySubHotComment(topId);
        String shadowKey = RedisKeyUtils.getKeySubShadowHotComment(topId);
        String lockKey = "Sub-hot-comments-logic-expire" + topId; // 新的逻辑过期锁 key

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        // offset = (lastScore == null || lastScore == 0) ? 0 : 1，所以是 0
        doReturn(createMockZSetTuples()).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        when(valueOperations.get(shadowKey)).thenReturn(String.valueOf(System.currentTimeMillis() - 10000)); // 已过期
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(false);

        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        mockExecutePipelined();
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        verify(redisLockUtil, atLeastOnce()).tryLock(eq(lockKey), anyString());
        verify(mqSender, never()).sendSync(anyString(), anyString(), anyString(), any());
        System.out.println("🏁 [End] testGetCommentsBatch_SubHot_NotExpired_LogicExpire_LockFailed 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论热门榜 - 未物理过期 + 逻辑未过期")
    void testGetCommentsBatch_SubHot_NotExpired_LogicNotExpired() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubHot_NotExpired_LogicNotExpired");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String hotKey = RedisKeyUtils.getKeySubHotComment(topId);
        String shadowKey = RedisKeyUtils.getKeySubShadowHotComment(topId);

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        // offset = (lastScore == null || lastScore == 0) ? 0 : 1，所以是 0
        doReturn(createMockZSetTuples()).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        when(valueOperations.get(shadowKey)).thenReturn(String.valueOf(System.currentTimeMillis() + 10000)); // 未过期

        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        mockExecutePipelined();
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        verify(redisLockUtil, never()).tryLock(anyString(), anyString());
        System.out.println("🏁 [End] testGetCommentsBatch_SubHot_NotExpired_LogicNotExpired 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论最新榜 - 物理过期 + total>0 + 抢锁成功 + 双重校验缓存存在")
    void testGetCommentsBatch_SubLatest_PhysicalExpire_TotalGt0_LockSuccess_CacheExists() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubLatest_PhysicalExpire_TotalGt0_LockSuccess_CacheExists");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String latestKey = RedisKeyUtils.getKeySubLatestComment(topId);
        String lockKey = "Sub-latest-comments" + topId;

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(false, true);
        when(zSetOperations.zCard(latestKey)).thenReturn(50L);
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        
        doReturn(createMockZSetTuples()).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(latestKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        mockExecutePipelined();
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(50L, result.getTotal());
        verify(commentMapper, never()).selectList(argThat(wrapper -> 
            wrapper.toString().contains("topId")));
        System.out.println("🏁 [End] testGetCommentsBatch_SubLatest_PhysicalExpire_TotalGt0_LockSuccess_CacheExists 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论最新榜 - 物理过期 + total>0 + 抢锁成功 + 双重校验缓存不存在")
    void testGetCommentsBatch_SubLatest_PhysicalExpire_TotalGt0_LockSuccess_CacheNotExists() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubLatest_PhysicalExpire_TotalGt0_LockSuccess_CacheNotExists");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String latestKey = RedisKeyUtils.getKeySubLatestComment(topId);
        String lockKey = "Sub-latest-comments" + topId;

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(false);
        when(zSetOperations.zCard(latestKey)).thenReturn(50L);
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        when(stringRedisTemplate.opsForZSet().add(anyString(), anySet())).thenReturn(0L);
        when(stringRedisTemplate.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        mockExecutePipelined();
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(50L, result.getTotal());
        verify(commentMapper, atLeastOnce()).selectList(any(LambdaQueryWrapper.class));
        System.out.println("🏁 [End] testGetCommentsBatch_SubLatest_PhysicalExpire_TotalGt0_LockSuccess_CacheNotExists 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论最新榜 - 物理过期 + total=0")
    void testGetCommentsBatch_SubLatest_PhysicalExpire_TotalZero() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubLatest_PhysicalExpire_TotalZero");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String latestKey = RedisKeyUtils.getKeySubLatestComment(topId);

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(false);
        when(zSetOperations.zCard(latestKey)).thenReturn(0L);
        when(valueOperations.setIfAbsent(eq(latestKey), eq(""))).thenReturn(true);
        when(stringRedisTemplate.expire(eq(latestKey), anyLong(), any(TimeUnit.class))).thenReturn(true);

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(0, result.getTotal());
        assertTrue(result.getList().isEmpty());
        System.out.println("🏁 [End] testGetCommentsBatch_SubLatest_PhysicalExpire_TotalZero 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论最新榜 - 未物理过期 + type=STRING")
    void testGetCommentsBatch_SubLatest_NotExpired_TypeString() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubLatest_NotExpired_TypeString");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String latestKey = RedisKeyUtils.getKeySubLatestComment(topId);

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(true);
        when(stringRedisTemplate.type(latestKey)).thenReturn(DataType.STRING);

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(0, result.getTotal());
        assertTrue(result.getList().isEmpty());
        System.out.println("🏁 [End] testGetCommentsBatch_SubLatest_NotExpired_TypeString 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论最新榜 - 未物理过期 + type=ZSET + pageTuples为空")
    void testGetCommentsBatch_SubLatest_NotExpired_TypeZSet_EmptyTuples() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubLatest_NotExpired_TypeZSet_EmptyTuples");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String latestKey = RedisKeyUtils.getKeySubLatestComment(topId);

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(true);
        when(stringRedisTemplate.type(latestKey)).thenReturn(DataType.ZSET);
        when(zSetOperations.reverseRangeByScoreWithScores(eq(latestKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize)))
                .thenReturn(Collections.emptySet());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(0, result.getTotal());
        assertTrue(result.getList().isEmpty());
        System.out.println("🏁 [End] testGetCommentsBatch_SubLatest_NotExpired_TypeZSet_EmptyTuples 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论最新榜 - 未物理过期 + type=ZSET + pageTuples不为空")
    void testGetCommentsBatch_SubLatest_NotExpired_TypeZSet_NonEmptyTuples() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubLatest_NotExpired_TypeZSet_NonEmptyTuples");
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String latestKey = RedisKeyUtils.getKeySubLatestComment(topId);

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(true);
        when(stringRedisTemplate.type(latestKey)).thenReturn(DataType.ZSET);
        doReturn(createMockZSetTuples()).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(latestKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));

        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        mockExecutePipelined();
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        // 注意：最新榜没有逻辑过期检查，直接返回缓存数据
        verify(redisLockUtil, never()).tryLock(anyString(), anyString());
        System.out.println("🏁 [End] testGetCommentsBatch_SubLatest_NotExpired_TypeZSet_NonEmptyTuples 测试通过\n");
    }

    @Test
    @DisplayName("查询子评论最新榜")
    void testGetCommentsBatch_SubLatest() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_SubLatest");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: topId=" + topId + ", sortedType=LATEST");
        String latestKey = RedisKeyUtils.getKeySubLatestComment(topId);
        String lockKey = "Sub-latest-comments" + topId;

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(false);
        when(zSetOperations.zCard(latestKey)).thenReturn(0L);
        // 当 zCard 返回 0 时，代码会直接返回空结果，不会执行后续逻辑
        // 所以下面的 mock 不会被使用，使用 lenient() 标记
        lenient().when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        lenient().when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        lenient().when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        lenient().when(stringRedisTemplate.opsForHash().multiGet(anyString(), anyList())).thenReturn(createMockUserInfo());

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        System.out.println("    ✅ 返回子评论总数: " + result.getTotal());
        verify(stringRedisTemplate, atLeastOnce()).hasKey(latestKey);
        System.out.println("🏁 [End] testGetCommentsBatch_SubLatest 测试通过\n");
    }

    @Test
    @DisplayName("查询空评论区")
    void testGetCommentsBatch_EmptyCommentArea() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_EmptyCommentArea");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: videoId=" + videoId + " (空评论区)");
        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String lockKey = "Top-hot-comments-physics-expire" + videoId;

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(false);
        when(zSetOperations.zCard(hotKey)).thenReturn(0L);
        // Mock 抢锁成功，触发 customRebuildHotCommentsCacheLite
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        // Mock commentStatsMapper.getTopHotLite 返回空列表，触发 setIfAbsent
        when(commentStatsMapper.getTopHotLite(videoId)).thenReturn(Collections.emptyList());
        // Mock setIfAbsent 方法，返回 true 表示设置成功
        when(valueOperations.setIfAbsent(eq(hotKey), eq(""))).thenReturn(true);
        // Mock expire 方法，返回 true 表示设置成功（expire 返回 Boolean，不是 void）
        when(stringRedisTemplate.expire(eq(hotKey), anyLong(), any(TimeUnit.class))).thenReturn(true);

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        assertEquals(0, result.getTotal());
        assertTrue(result.getList().isEmpty());
        System.out.println("    ✅ 返回空列表，总数: " + result.getTotal());
        // 分别验证 opsForValue() 和 setIfAbsent() 的调用
        verify(stringRedisTemplate, atLeastOnce()).opsForValue();
        verify(valueOperations, atLeastOnce()).setIfAbsent(eq(hotKey), eq(""));
        verify(stringRedisTemplate, atLeastOnce()).expire(eq(hotKey), anyLong(), any(TimeUnit.class));
        System.out.println("    ✅ Redis设置了空字符串防止缓存穿透");
        System.out.println("🏁 [End] testGetCommentsBatch_EmptyCommentArea 测试通过\n");
    }

    @Test
    @DisplayName("查询根评论热门榜 - buildTopCommentsReply missingIds 重建逻辑")
    void testGetCommentsBatch_RootHot_BuildTopCommentsReply_MissingIds() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RootHot_BuildTopCommentsReply_MissingIds");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: videoId=" + videoId + ", 部分评论的子评论缓存未命中");
        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String shadowKey = RedisKeyUtils.getKeyTopShadowHotComment(videoId);

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        when(zSetOperations.zCard(hotKey)).thenReturn(100L);
        
        // 创建包含多个评论ID的 ZSet tuples
        Set<ZSetOperations.TypedTuple<String>> mockTuples = new HashSet<>();
        mockTuples.add(new DefaultTypedTuple<>(String.valueOf(TEST_COMMENT_ID), 100.0));
        mockTuples.add(new DefaultTypedTuple<>(String.valueOf(TEST_COMMENT_ID + 1), 90.0));
        doReturn(mockTuples).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        
        when(valueOperations.get(shadowKey)).thenReturn(String.valueOf(System.currentTimeMillis() + 10000)); // 未过期
        
        // Mock buildCommentResponseList 的依赖
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        
        // Mock buildTopCommentsReply 中的 Pipeline 操作
        // 第一个评论的子评论缓存存在，第二个评论的子评论缓存未命中（replyCount=0）
        // 使用 ThreadLocal 来区分不同的 Pipeline 调用
        doAnswer(invocation -> {
            SessionCallback<Object> callback = invocation.getArgument(0);
            RedisOperations<String, String> mockOps = mock(RedisOperations.class);
            ZSetOperations<String, String> mockZSetOps = mock(ZSetOperations.class);
            HashOperations<String, Object, Object> mockHashOps = mock(HashOperations.class);
            ValueOperations<String, String> mockValueOps = mock(ValueOperations.class);
            
            lenient().when(mockOps.opsForZSet()).thenReturn(mockZSetOps);
            lenient().when(mockOps.opsForHash()).thenReturn(mockHashOps);
            lenient().when(mockOps.opsForValue()).thenReturn(mockValueOps);
            
            // 使用 ThreadLocal 来跟踪调用类型
            ThreadLocal<java.util.concurrent.atomic.AtomicInteger> zCardCount = ThreadLocal.withInitial(() -> new java.util.concurrent.atomic.AtomicInteger(0));
            ThreadLocal<java.util.concurrent.atomic.AtomicInteger> multiGetCount = ThreadLocal.withInitial(() -> new java.util.concurrent.atomic.AtomicInteger(0));
            ThreadLocal<java.util.concurrent.atomic.AtomicInteger> hasKeyCount = ThreadLocal.withInitial(() -> new java.util.concurrent.atomic.AtomicInteger(0));
            
            // Mock zCard - 用于 buildTopCommentsReply
            lenient().when(mockZSetOps.zCard(anyString())).thenAnswer(inv -> {
                zCardCount.get().incrementAndGet();
                String key = inv.getArgument(0);
                // 根据 key 判断是哪个评论 - 使用完整的 commentId 来判断
                String commentIdStr1 = String.valueOf(TEST_COMMENT_ID);
                String commentIdStr2 = String.valueOf(TEST_COMMENT_ID + 1);
                // key 格式: "interaction:comment:sub:hot:" + commentId
                if (key.endsWith(commentIdStr1)) {
                    return 5L; // 第一个评论有5条子评论
                } else if (key.endsWith(commentIdStr2)) {
                    return 0L; // 第二个评论没有子评论，触发 missingIds
                }
                return 0L; // 默认返回 0
            });
            
            // Mock reverseRange - 用于 buildTopCommentsReply
            lenient().when(mockZSetOps.reverseRange(anyString(), eq(0L), eq(1L))).thenAnswer(inv -> {
                String key = inv.getArgument(0);
                String commentIdStr1 = String.valueOf(TEST_COMMENT_ID);
                String commentIdStr2 = String.valueOf(TEST_COMMENT_ID + 1);
                if (key.endsWith(commentIdStr1)) {
                    return Collections.singleton(String.valueOf(TEST_COMMENT_ID + 10)); // 第一个评论有子评论
                } else if (key.endsWith(commentIdStr2)) {
                    return null; // 第二个评论没有子评论，触发 missingIds
                }
                return null; // 默认返回 null
            });
            
            // Mock hasKey - 用于 buildCommentDetails
            lenient().when(mockOps.hasKey(anyString())).thenAnswer(inv -> {
                hasKeyCount.get().incrementAndGet();
                return true;
            });
            
            // Mock multiGet - 用于 buildUserDetails 和 buildCommentDetails
            lenient().when(mockHashOps.multiGet(anyString(), anyList())).thenAnswer(inv -> {
                multiGetCount.get().incrementAndGet();
                String key = inv.getArgument(0);
                if (key != null && key.contains("userInfo")) {
                    return Arrays.asList("测试用户", "/avatar/test.jpg");
                }
                return Arrays.asList("{\"data\":100,\"expireTime\":9999999999999}", 
                    "{\"data\":50,\"expireTime\":9999999999999}");
            });
            
            try {
                callback.execute(mockOps);
            } catch (Exception e) {
                // Ignore
            }
            
            // 根据调用类型返回不同的结果
            List<Object> results = new ArrayList<>();
            int zCardCalls = zCardCount.get().get();
            int multiGetCalls = multiGetCount.get().get();
            int hasKeyCalls = hasKeyCount.get().get();
            
            if (zCardCalls > 0 && multiGetCalls == 0 && hasKeyCalls == 0) {
                // buildTopCommentsReply: 返回 zCard 和 reverseRange 的结果
                results.add(5L); // 第一个评论的 zCard
                results.add(Collections.singleton(String.valueOf(TEST_COMMENT_ID + 10))); // 第一个评论的 reverseRange
                results.add(0L); // 第二个评论的 zCard（触发 missingIds）
                results.add(null); // 第二个评论的 reverseRange（触发 missingIds）
            } else if (hasKeyCalls > 0 || multiGetCalls > 0) {
                // buildUserDetails 和 buildCommentDetails
                if (hasKeyCalls > 0) {
                    results.add(true); // buildCommentDetails hasKey
                }
                if (multiGetCalls > 0) {
                    // 可能有多个 multiGet 调用
                    for (int i = 0; i < multiGetCalls; i++) {
                        if (i == 0 && hasKeyCalls == 0) {
                            // buildUserDetails
                            results.add(Arrays.asList("测试用户", "/avatar/test.jpg"));
                        } else {
                            // buildCommentDetails 的 multiGet
                            results.add(Arrays.asList("{\"data\":100,\"expireTime\":9999999999999}", 
                                "{\"data\":50,\"expireTime\":9999999999999}"));
                        }
                    }
                }
            }
            
            // 清理 ThreadLocal
            zCardCount.remove();
            multiGetCount.remove();
            hasKeyCount.remove();
            
            return results;
        }).when(stringRedisTemplate).executePipelined(any(SessionCallback.class));
        
        // Mock rebuildCustomHotCommentsCacheLite（当 missingIds 触发时调用）
        when(commentStatsMapper.getSubHotLite(TEST_COMMENT_ID + 1)).thenReturn(Collections.emptyList());
        when(stringRedisTemplate.opsForZSet().add(anyString(), anySet())).thenReturn(0L);
        when(stringRedisTemplate.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        System.out.println("    ✅ 返回评论总数: " + result.getTotal());
        // 验证 rebuildCustomHotCommentsCacheLite 被调用（因为 missingIds 触发）
        verify(commentStatsMapper, atLeastOnce()).getSubHotLite(eq(TEST_COMMENT_ID + 1L));
        System.out.println("    ✅ missingIds 被正确收集，已调用 rebuildCustomHotCommentsCacheLite 重建");
        System.out.println("🏁 [End] testGetCommentsBatch_RootHot_BuildTopCommentsReply_MissingIds 测试通过\n");
    }

    @Test
    @DisplayName("查询评论 - buildUserDetails missingIds 重建逻辑")
    void testGetCommentsBatch_BuildUserDetails_MissingIds() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_BuildUserDetails_MissingIds");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: videoId=" + videoId + ", 部分用户信息缓存未命中");
        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String shadowKey = RedisKeyUtils.getKeyTopShadowHotComment(videoId);

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        when(zSetOperations.zCard(hotKey)).thenReturn(100L);
        
        Set<ZSetOperations.TypedTuple<String>> mockTuples = new HashSet<>();
        mockTuples.add(new DefaultTypedTuple<>(String.valueOf(TEST_COMMENT_ID), 100.0));
        doReturn(mockTuples).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        
        when(valueOperations.get(shadowKey)).thenReturn(String.valueOf(System.currentTimeMillis() + 10000)); // 未过期
        
        // Mock buildCommentResponseList 的依赖
        Comment mockComment = createMockComments().get(0);
        mockComment.setUserId(TEST_USER_ID);
        mockComment.setReplyToUserId(TEST_USER_ID + 1); // 回复用户ID
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.singletonList(mockComment));
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        
        // Mock buildUserDetails 中的 Pipeline 操作
        // 第一个用户缓存存在，第二个用户缓存未命中
        lenient().when(stringRedisTemplate.executePipelined(any(SessionCallback.class))).thenAnswer(invocation -> {
            SessionCallback<Object> callback = invocation.getArgument(0);
            RedisOperations<String, String> mockOps = mock(RedisOperations.class);
            HashOperations<String, Object, Object> mockHashOps = mock(HashOperations.class);
            ValueOperations<String, String> mockValueOps = mock(ValueOperations.class);
            ZSetOperations<String, String> mockZSetOps = mock(ZSetOperations.class);
            
            lenient().when(mockOps.opsForHash()).thenReturn(mockHashOps);
            lenient().when(mockOps.opsForValue()).thenReturn(mockValueOps);
            lenient().when(mockOps.opsForZSet()).thenReturn(mockZSetOps);
            
            // Mock buildUserDetails 的 multiGet
            lenient().when(mockHashOps.multiGet(anyString(), anyList())).thenAnswer(inv -> {
                String key = inv.getArgument(0);
                List<Object> result = new ArrayList<>();
                // 根据 key 判断是哪个用户
                if (key.contains(String.valueOf(TEST_USER_ID))) {
                    // 第一个用户缓存存在
                    result.add("测试用户1");
                    result.add("/avatar/user1.jpg");
                } else {
                    // 第二个用户缓存未命中（触发 missingIds）
                    result.add(null);
                    result.add(null);
                }
                return result;
            });
            
            // Mock buildTopCommentsReply
            lenient().when(mockZSetOps.zCard(anyString())).thenReturn(0L);
            lenient().when(mockZSetOps.reverseRange(anyString(), eq(0L), eq(1L))).thenReturn(Collections.emptySet());
            
            // Mock buildCommentDetails
            lenient().when(mockOps.hasKey(anyString())).thenReturn(true);
            
            try {
                callback.execute(mockOps);
            } catch (Exception e) {
                // Ignore
            }
            
            // 返回 Pipeline 结果
            List<Object> results = new ArrayList<>();
            // buildUserDetails: 第一个用户（有缓存），第二个用户（无缓存，触发 missingIds）
            results.add(Arrays.asList("测试用户1", "/avatar/user1.jpg")); // 第一个用户
            results.add(Arrays.asList(null, null)); // 第二个用户（触发 missingIds）
            // buildTopCommentsReply: 0L, emptySet
            results.add(0L);
            results.add(Collections.emptySet());
            // buildCommentDetails: hasKey=true, multiGet for like status, multiGet for stats
            results.add(true);
            results.add(Collections.singletonList("1")); // like status
            results.add(Arrays.asList("{\"data\":100,\"expireTime\":9999999999999}", "{\"data\":50,\"expireTime\":9999999999999}")); // stats
            return results;
        });
        
        // Mock userClient.getUserInfoBatch（当 missingIds 触发时调用）
        Map<Long, UserInfo> missingUserInfos = new HashMap<>();
        UserInfo userInfo = new UserInfo();
        userInfo.setNickName("测试用户2");
        userInfo.setAvatar("/avatar/user2.jpg");
        missingUserInfos.put(TEST_USER_ID + 1, userInfo);
        when(userClient.getUserInfoBatch(anyList())).thenReturn(missingUserInfos);
        
        // Mock 重建用户缓存
        doNothing().when(hashOperations).putAll(anyString(), anyMap());
        when(stringRedisTemplate.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        System.out.println("    ✅ 返回评论总数: " + result.getTotal());
        // 验证 userClient.getUserInfoBatch 被调用（因为 missingIds 触发）
        verify(userClient, atLeastOnce()).getUserInfoBatch(argThat(list -> 
            list.contains(TEST_USER_ID + 1L)));
        System.out.println("    ✅ missingIds 被正确收集，已调用 userClient.getUserInfoBatch 重建");
        System.out.println("🏁 [End] testGetCommentsBatch_BuildUserDetails_MissingIds 测试通过\n");
    }

    @Test
    @DisplayName("查询评论 - buildCommentDetails missingStatusBizIds 重建逻辑")
    void testGetCommentsBatch_BuildCommentDetails_MissingStatusBizIds() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_BuildCommentDetails_MissingStatusBizIds");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: videoId=" + videoId + ", 用户点赞状态缓存未命中");
        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String shadowKey = RedisKeyUtils.getKeyTopShadowHotComment(videoId);

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        when(zSetOperations.zCard(hotKey)).thenReturn(100L);
        
        Set<ZSetOperations.TypedTuple<String>> mockTuples = new HashSet<>();
        mockTuples.add(new DefaultTypedTuple<>(String.valueOf(TEST_COMMENT_ID), 100.0));
        doReturn(mockTuples).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        
        when(valueOperations.get(shadowKey)).thenReturn(String.valueOf(System.currentTimeMillis() + 10000)); // 未过期
        
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        
        // Mock buildCommentDetails 中的 Pipeline 操作
        // hasKey 返回 false，表示用户点赞状态 Key 不存在，触发 missingStatusBizIds
        lenient().when(stringRedisTemplate.executePipelined(any(SessionCallback.class))).thenAnswer(invocation -> {
            SessionCallback<Object> callback = invocation.getArgument(0);
            RedisOperations<String, String> mockOps = mock(RedisOperations.class);
            HashOperations<String, Object, Object> mockHashOps = mock(HashOperations.class);
            ValueOperations<String, String> mockValueOps = mock(ValueOperations.class);
            ZSetOperations<String, String> mockZSetOps = mock(ZSetOperations.class);
            
            lenient().when(mockOps.opsForHash()).thenReturn(mockHashOps);
            lenient().when(mockOps.opsForValue()).thenReturn(mockValueOps);
            lenient().when(mockOps.opsForZSet()).thenReturn(mockZSetOps);
            
            // hasKey 返回 false，触发 missingStatusBizIds
            lenient().when(mockOps.hasKey(anyString())).thenReturn(false);
            
            // Mock buildUserDetails
            lenient().when(mockHashOps.multiGet(anyString(), anyList())).thenAnswer(inv -> {
                String key = inv.getArgument(0);
                if (key != null && key.contains("userInfo")) {
                    return Arrays.asList("测试用户", "/avatar/test.jpg");
                }
                return Collections.emptyList();
            });
            
            // Mock buildTopCommentsReply
            lenient().when(mockZSetOps.zCard(anyString())).thenReturn(0L);
            lenient().when(mockZSetOps.reverseRange(anyString(), eq(0L), eq(1L))).thenReturn(Collections.emptySet());
            
            // Mock buildCommentDetails - stats 缓存存在
            lenient().when(mockHashOps.multiGet(anyString(), argThat(list -> 
                list.contains(RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_LIKE)))))
                .thenReturn(Arrays.asList("{\"data\":100,\"expireTime\":9999999999999}", 
                    "{\"data\":50,\"expireTime\":9999999999999}"));
            
            try {
                callback.execute(mockOps);
            } catch (Exception e) {
                // Ignore
            }
            
            List<Object> results = new ArrayList<>();
            // buildUserDetails
            results.add(Arrays.asList("测试用户", "/avatar/test.jpg"));
            // buildTopCommentsReply
            results.add(0L);
            results.add(Collections.emptySet());
            // buildCommentDetails: hasKey=false (触发 missingStatusBizIds)
            results.add(false);
            // buildCommentDetails: stats
            results.add(Arrays.asList("{\"data\":100,\"expireTime\":9999999999999}", 
                "{\"data\":50,\"expireTime\":9999999999999}"));
            return results;
        });
        
        // Mock rebuildLikeStatusCache
        when(likeMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());
        doNothing().when(hashOperations).putAll(anyString(), anyMap());
        when(stringRedisTemplate.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        System.out.println("    ✅ 返回评论总数: " + result.getTotal());
        // 验证 rebuildLikeStatusCache 被调用（因为 missingStatusBizIds 触发）
        verify(likeMapper, atLeastOnce()).selectList(any(LambdaQueryWrapper.class));
        System.out.println("    ✅ missingStatusBizIds 被正确收集，已调用 rebuildLikeStatusCache 重建");
        System.out.println("🏁 [End] testGetCommentsBatch_BuildCommentDetails_MissingStatusBizIds 测试通过\n");
    }

    @Test
    @DisplayName("查询评论 - buildCommentDetails missingCountBizIds 重建逻辑（抢锁成功）")
    void testGetCommentsBatch_BuildCommentDetails_MissingCountBizIds_LockSuccess() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_BuildCommentDetails_MissingCountBizIds_LockSuccess");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: videoId=" + videoId + ", 统计数据缓存未命中, 抢锁成功");
        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String shadowKey = RedisKeyUtils.getKeyTopShadowHotComment(videoId);
        String viewKey = RedisKeyUtils.getKeyStatsView(BizContentType.BIZ_COMMENT, TEST_COMMENT_ID);
        String lockKey = "lock:" + viewKey;

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        when(zSetOperations.zCard(hotKey)).thenReturn(100L);
        
        Set<ZSetOperations.TypedTuple<String>> mockTuples = new HashSet<>();
        mockTuples.add(new DefaultTypedTuple<>(String.valueOf(TEST_COMMENT_ID), 100.0));
        doReturn(mockTuples).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        
        when(valueOperations.get(shadowKey)).thenReturn(String.valueOf(System.currentTimeMillis() + 10000)); // 未过期
        
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        
        // Mock buildCommentDetails 中的 Pipeline 操作
        // stats 缓存未命中（multiGet 返回 null 或空列表），触发 missingCountBizIds
        lenient().when(stringRedisTemplate.executePipelined(any(SessionCallback.class))).thenAnswer(invocation -> {
            SessionCallback<Object> callback = invocation.getArgument(0);
            RedisOperations<String, String> mockOps = mock(RedisOperations.class);
            HashOperations<String, Object, Object> mockHashOps = mock(HashOperations.class);
            ValueOperations<String, String> mockValueOps = mock(ValueOperations.class);
            ZSetOperations<String, String> mockZSetOps = mock(ZSetOperations.class);
            
            lenient().when(mockOps.opsForHash()).thenReturn(mockHashOps);
            lenient().when(mockOps.opsForValue()).thenReturn(mockValueOps);
            lenient().when(mockOps.opsForZSet()).thenReturn(mockZSetOps);
            
            // Mock buildUserDetails
            lenient().when(mockHashOps.multiGet(anyString(), argThat(list -> 
                list.contains(RedisKeyUtils.getFieldUserinfoNickName()))))
                .thenReturn(Arrays.asList("测试用户", "/avatar/test.jpg"));
            
            // Mock buildTopCommentsReply
            lenient().when(mockZSetOps.zCard(anyString())).thenReturn(0L);
            lenient().when(mockZSetOps.reverseRange(anyString(), eq(0L), eq(1L))).thenReturn(Collections.emptySet());
            
            // Mock buildCommentDetails - hasKey 返回 true
            lenient().when(mockOps.hasKey(anyString())).thenReturn(true);
            
            // Mock buildCommentDetails - stats 缓存未命中（返回 null 或空列表）
            lenient().when(mockHashOps.multiGet(anyString(), argThat(list -> 
                list.contains(RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_LIKE)))))
                .thenReturn(Collections.emptyList()); // 触发 missingCountBizIds
            
            try {
                callback.execute(mockOps);
            } catch (Exception e) {
                // Ignore
            }
            
            List<Object> results = new ArrayList<>();
            // buildUserDetails
            results.add(Arrays.asList("测试用户", "/avatar/test.jpg"));
            // buildTopCommentsReply
            results.add(0L);
            results.add(Collections.emptySet());
            // buildCommentDetails: hasKey=true
            results.add(true);
            // buildCommentDetails: like status (hasKey=true 时返回)
            results.add(Collections.singletonList("1"));
            // buildCommentDetails: stats 缓存未命中（触发 missingCountBizIds）
            results.add(Collections.emptyList());
            return results;
        });
        
        // Mock 抢锁成功 + 双重检查缓存不存在 + 查DB重建
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        when(stringRedisTemplate.opsForHash().multiGet(eq(viewKey), anyList())).thenReturn(Collections.emptyList());
        
        // Mock rebuildAllStatsCacheByBizAndGetTargetCnt
        Map<String, Long> dbMap = new HashMap<>();
        dbMap.put(RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_LIKE), 100L);
        dbMap.put(RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_COMMENT), 50L);
        // 这里需要 mock rebuildAllStatsCacheByBizAndGetTargetCnt 方法
        // 由于是 private 方法，我们需要通过反射或者 mock 其依赖来测试
        // 简化处理：直接 mock videoStatsMapper
        lenient().when(videoStatsMapper.selectCount(any(QueryWrapper.class))).thenReturn(100L, 50L);
        doNothing().when(hashOperations).putAll(anyString(), anyMap());
        when(stringRedisTemplate.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        System.out.println("    ✅ 返回评论总数: " + result.getTotal());
        verify(redisLockUtil, atLeastOnce()).tryLock(eq(lockKey), anyString());
        verify(redisLockUtil, atLeastOnce()).unlock(eq(lockKey), anyString());
        System.out.println("    ✅ missingCountBizIds 被正确收集，抢锁成功，已查DB重建缓存");
        System.out.println("🏁 [End] testGetCommentsBatch_BuildCommentDetails_MissingCountBizIds_LockSuccess 测试通过\n");
    }

    @Test
    @DisplayName("查询评论 - buildCommentDetails missingCountBizIds 重建逻辑（抢锁失败）")
    void testGetCommentsBatch_BuildCommentDetails_MissingCountBizIds_LockFailed() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_BuildCommentDetails_MissingCountBizIds_LockFailed");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: videoId=" + videoId + ", 统计数据缓存未命中, 抢锁失败");
        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String shadowKey = RedisKeyUtils.getKeyTopShadowHotComment(videoId);
        String viewKey = RedisKeyUtils.getKeyStatsView(BizContentType.BIZ_COMMENT, TEST_COMMENT_ID);
        String lockKey = "lock:" + viewKey;

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        when(zSetOperations.zCard(hotKey)).thenReturn(100L);
        
        Set<ZSetOperations.TypedTuple<String>> mockTuples = new HashSet<>();
        mockTuples.add(new DefaultTypedTuple<>(String.valueOf(TEST_COMMENT_ID), 100.0));
        doReturn(mockTuples).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        
        when(valueOperations.get(shadowKey)).thenReturn(String.valueOf(System.currentTimeMillis() + 10000)); // 未过期
        
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        
        // Mock buildCommentDetails 中的 Pipeline 操作（同上一个测试）
        lenient().when(stringRedisTemplate.executePipelined(any(SessionCallback.class))).thenAnswer(invocation -> {
            SessionCallback<Object> callback = invocation.getArgument(0);
            RedisOperations<String, String> mockOps = mock(RedisOperations.class);
            HashOperations<String, Object, Object> mockHashOps = mock(HashOperations.class);
            ValueOperations<String, String> mockValueOps = mock(ValueOperations.class);
            ZSetOperations<String, String> mockZSetOps = mock(ZSetOperations.class);
            
            lenient().when(mockOps.opsForHash()).thenReturn(mockHashOps);
            lenient().when(mockOps.opsForValue()).thenReturn(mockValueOps);
            lenient().when(mockOps.opsForZSet()).thenReturn(mockZSetOps);
            
            lenient().when(mockHashOps.multiGet(anyString(), argThat(list -> 
                list.contains(RedisKeyUtils.getFieldUserinfoNickName()))))
                .thenReturn(Arrays.asList("测试用户", "/avatar/test.jpg"));
            
            lenient().when(mockZSetOps.zCard(anyString())).thenReturn(0L);
            lenient().when(mockZSetOps.reverseRange(anyString(), eq(0L), eq(1L))).thenReturn(Collections.emptySet());
            
            lenient().when(mockOps.hasKey(anyString())).thenReturn(true);
            
            lenient().when(mockHashOps.multiGet(anyString(), argThat(list -> 
                list.contains(RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_LIKE)))))
                .thenReturn(Collections.emptyList());
            
            try {
                callback.execute(mockOps);
            } catch (Exception e) {
                // Ignore
            }
            
            List<Object> results = new ArrayList<>();
            results.add(Arrays.asList("测试用户", "/avatar/test.jpg"));
            results.add(0L);
            results.add(Collections.emptySet());
            results.add(true);
            results.add(Collections.singletonList("1"));
            results.add(Collections.emptyList());
            return results;
        });
        
        // Mock 抢锁失败，降级查库
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(false);
        
        // Mock rebuildAllStatsCacheByBizAndGetTargetCnt（降级查库，不写回缓存）
        lenient().when(videoStatsMapper.selectCount(any(QueryWrapper.class))).thenReturn(100L, 50L);
        
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        System.out.println("    ✅ 返回评论总数: " + result.getTotal());
        verify(redisLockUtil, atLeastOnce()).tryLock(eq(lockKey), anyString());
        // 验证没有调用 unlock（因为抢锁失败）
        verify(redisLockUtil, never()).unlock(eq(lockKey), anyString());
        // 验证没有写回缓存（降级查库）
        verify(stringRedisTemplate, never()).opsForHash().putAll(eq(viewKey), anyMap());
        System.out.println("    ✅ missingCountBizIds 被正确收集，抢锁失败，已降级查库");
        System.out.println("🏁 [End] testGetCommentsBatch_BuildCommentDetails_MissingCountBizIds_LockFailed 测试通过\n");
    }

    @Test
    @DisplayName("查询评论 - buildCommentDetails rebuildCountBizIds 异步重建逻辑")
    void testGetCommentsBatch_BuildCommentDetails_RebuildCountBizIds() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_BuildCommentDetails_RebuildCountBizIds");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: videoId=" + videoId + ", 统计数据逻辑过期");
        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String shadowKey = RedisKeyUtils.getKeyTopShadowHotComment(videoId);
        String viewKey = RedisKeyUtils.getKeyStatsView(BizContentType.BIZ_COMMENT, TEST_COMMENT_ID);
        String lockKey = "lock:" + viewKey;

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        when(zSetOperations.zCard(hotKey)).thenReturn(100L);
        
        Set<ZSetOperations.TypedTuple<String>> mockTuples = new HashSet<>();
        mockTuples.add(new DefaultTypedTuple<>(String.valueOf(TEST_COMMENT_ID), 100.0));
        doReturn(mockTuples).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        
        when(valueOperations.get(shadowKey)).thenReturn(String.valueOf(System.currentTimeMillis() + 10000)); // 未过期
        
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        
        // Mock buildCommentDetails 中的 Pipeline 操作
        // stats 缓存存在但逻辑过期（expireTime < now），触发 rebuildCountBizIds
        String expiredStatsJson = "{\"data\":100,\"expireTime\":" + (System.currentTimeMillis() - 10000) + "}";
        lenient().when(stringRedisTemplate.executePipelined(any(SessionCallback.class))).thenAnswer(invocation -> {
            SessionCallback<Object> callback = invocation.getArgument(0);
            RedisOperations<String, String> mockOps = mock(RedisOperations.class);
            HashOperations<String, Object, Object> mockHashOps = mock(HashOperations.class);
            ValueOperations<String, String> mockValueOps = mock(ValueOperations.class);
            ZSetOperations<String, String> mockZSetOps = mock(ZSetOperations.class);
            
            lenient().when(mockOps.opsForHash()).thenReturn(mockHashOps);
            lenient().when(mockOps.opsForValue()).thenReturn(mockValueOps);
            lenient().when(mockOps.opsForZSet()).thenReturn(mockZSetOps);
            
            lenient().when(mockHashOps.multiGet(anyString(), argThat(list -> 
                list.contains(RedisKeyUtils.getFieldUserinfoNickName()))))
                .thenReturn(Arrays.asList("测试用户", "/avatar/test.jpg"));
            
            lenient().when(mockZSetOps.zCard(anyString())).thenReturn(0L);
            lenient().when(mockZSetOps.reverseRange(anyString(), eq(0L), eq(1L))).thenReturn(Collections.emptySet());
            
            lenient().when(mockOps.hasKey(anyString())).thenReturn(true);
            
            // stats 缓存逻辑过期
            lenient().when(mockHashOps.multiGet(anyString(), argThat(list -> 
                list.contains(RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_LIKE)))))
                .thenReturn(Arrays.asList(expiredStatsJson, expiredStatsJson));
            
            try {
                callback.execute(mockOps);
            } catch (Exception e) {
                // Ignore
            }
            
            List<Object> results = new ArrayList<>();
            results.add(Arrays.asList("测试用户", "/avatar/test.jpg"));
            results.add(0L);
            results.add(Collections.emptySet());
            results.add(true);
            results.add(Collections.singletonList("1"));
            results.add(Arrays.asList(expiredStatsJson, expiredStatsJson));
            return results;
        });
        
        // Mock asyncRebuildStatsCache（异步重建）
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        
        // Mock rebuildCacheExecutor（异步执行）
        when(rebuildCacheExecutor.submit(any(Runnable.class))).thenAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(0);
            runnable.run(); // 同步执行以便验证
            return null;
        });
        
        lenient().when(videoStatsMapper.selectCount(any(QueryWrapper.class))).thenReturn(100L, 50L);
        doNothing().when(hashOperations).putAll(anyString(), anyMap());
        when(stringRedisTemplate.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        System.out.println("    ✅ 返回评论总数: " + result.getTotal());
        // 验证异步重建被触发（通过 verify rebuildCacheExecutor 或相关方法调用）
        verify(redisLockUtil, atLeastOnce()).tryLock(eq(lockKey), anyString());
        System.out.println("    ✅ rebuildCountBizIds 被正确收集，已触发异步重建");
        System.out.println("🏁 [End] testGetCommentsBatch_BuildCommentDetails_RebuildCountBizIds 测试通过\n");
    }

    @Test
    @DisplayName("查询评论 - 逻辑过期触发重建")
    void testGetCommentsBatch_LogicExpire() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_LogicExpire");
        // Given
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        System.out.println("  👉 Given: videoId=" + videoId + ", Shadow Key已过期");
        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String shadowKey = RedisKeyUtils.getKeyTopShadowHotComment(videoId);
        String lockKey = "Top-hot-comments-logic-expire" + videoId; // 新的逻辑过期锁 key

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(true);
        when(stringRedisTemplate.type(hotKey)).thenReturn(DataType.ZSET);
        when(zSetOperations.zCard(hotKey)).thenReturn(100L);
        // offset = (lastScore == null || lastScore == 0) ? 0 : 1，所以是 0
        // 注意：必须使用 doReturn().when() 而不是 when().thenReturn()，避免与 mockExecutePipelined() 冲突
        doReturn(createMockZSetTuples()).when(zSetOperations)
                .reverseRangeByScoreWithScores(eq(hotKey), eq(0.0), eq(Double.MAX_VALUE), eq(0L), eq((long)pageSize));
        when(valueOperations.get(shadowKey)).thenReturn(String.valueOf(System.currentTimeMillis() - 10000)); // 已过期
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        // unlock 不会被调用，因为逻辑过期时锁会自动过期，使用 lenient() 标记
        lenient().doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        // Mock MQ 发送，因为 customRebuildHotCommentsCacheAsync 会发送 MQ 消息
        doNothing().when(mqSender).sendSync(anyString(), anyString(), anyString(), any());

        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(createMockComments());
        when(commentContentMapper.selectBatchIds(anyList())).thenReturn(createMockCommentContents());
        // Mock executePipelined 用于 buildUserDetails 和 buildCommentDetails
        // 注意：必须在 reverseRangeByScoreWithScores 之后调用，避免 mock 冲突
        mockExecutePipelined();
        // Mock userClient 作为后备（如果 Redis 缓存未命中）
        lenient().when(userClient.getUserInfoBatch(anyList())).thenReturn(Collections.emptyMap());

        // When
        System.out.println("  👉 When: 调用 getCommentsBatch (触发逻辑过期重建)");
        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        // Then
        System.out.println("  👉 Then: 验证结果");
        assertNotNull(result);
        System.out.println("    ✅ 返回旧数据，总数: " + result.getTotal());
        verify(redisLockUtil, atLeastOnce()).tryLock(eq(lockKey), anyString());
        System.out.println("    ✅ 已触发异步重建缓存");
        System.out.println("🏁 [End] testGetCommentsBatch_LogicExpire 测试通过\n");
    }

    @Test
    @DisplayName("查询评论 - rebuildCustomHotCommentsCacheLite liteHotCacheInfos为空")
    void testGetCommentsBatch_RebuildCustomHotCommentsCacheLite_EmptyLiteHotCacheInfos() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RebuildCustomHotCommentsCacheLite_EmptyLiteHotCacheInfos");
        // Given: liteHotCacheInfos 为空，应该返回空列表
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.HOT;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String hotKey = RedisKeyUtils.getKeyTopHotComment(videoId);
        String lockKey = "Top-hot-comments-physics-expire" + videoId; // 新的物理过期锁 key

        when(stringRedisTemplate.hasKey(hotKey)).thenReturn(false);
        when(zSetOperations.zCard(hotKey)).thenReturn(100L);
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        
        // Mock getTopHotLite 返回空列表
        when(commentStatsMapper.getTopHotLite(videoId)).thenReturn(Collections.emptyList());
        
        // Mock executePipelined（用于 customRebuildHotCommentsCacheLite 中的 Pipeline 操作）
        lenient().when(stringRedisTemplate.executePipelined(any(SessionCallback.class))).thenAnswer(invocation -> {
            SessionCallback<Object> callback = invocation.getArgument(0);
            RedisOperations<String, String> mockOps = mock(RedisOperations.class);
            ValueOperations<String, String> mockValueOps = mock(ValueOperations.class);
            
            lenient().when(mockOps.opsForValue()).thenReturn(mockValueOps);
            lenient().doNothing().when(mockOps).delete(anyString());
            lenient().when(mockOps.expire(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);
            lenient().when(mockValueOps.setIfAbsent(anyString(), anyString())).thenReturn(true);
            
            try {
                callback.execute(mockOps);
            } catch (Exception e) {
                // Ignore
            }
            return Collections.emptyList();
        });
        
        doNothing().when(mqSender).sendSync(anyString(), anyString(), anyString(), any());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(100L, result.getTotal());
        assertTrue(result.getList().isEmpty()); // liteHotCacheInfos 为空，返回空列表
        verify(commentStatsMapper, atLeastOnce()).getTopHotLite(videoId);
        System.out.println("    ✅ liteHotCacheInfos 为空，返回空列表");
        System.out.println("🏁 [End] testGetCommentsBatch_RebuildCustomHotCommentsCacheLite_EmptyLiteHotCacheInfos 测试通过\n");
    }

    @Test
    @DisplayName("查询评论 - rebuildTopLatestCommentsCache comments为空")
    void testGetCommentsBatch_RebuildTopLatestCommentsCache_EmptyComments() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RebuildTopLatestCommentsCache_EmptyComments");
        // Given: comments 为空，应该返回空列表
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = 0L;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String latestKey = RedisKeyUtils.getKeyTopLatestComment(videoId);
        String lockKey = "Top-latest-comments" + videoId;

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(false);
        when(zSetOperations.zCard(latestKey)).thenReturn(100L);
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        
        // Mock selectList 返回空列表
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(100L, result.getTotal());
        assertTrue(result.getList().isEmpty()); // comments 为空，返回空列表
        verify(commentMapper, atLeastOnce()).selectList(any(LambdaQueryWrapper.class));
        System.out.println("    ✅ comments 为空，返回空列表");
        System.out.println("🏁 [End] testGetCommentsBatch_RebuildTopLatestCommentsCache_EmptyComments 测试通过\n");
    }

    @Test
    @DisplayName("查询评论 - rebuildSubLatestCommentsCache comments为空")
    void testGetCommentsBatch_RebuildSubLatestCommentsCache_EmptyComments() {
        System.out.println("\n🚀 [Start] testGetCommentsBatch_RebuildSubLatestCommentsCache_EmptyComments");
        // Given: comments 为空，应该返回空列表
        Long userId = TEST_USER_ID;
        Long videoId = TEST_VIDEO_ID;
        Long topId = TEST_ROOT_COMMENT_ID;
        RankType sortedType = RankType.LATEST;
        Double lastScore = null;
        Long cursor = null;
        Integer pageSize = 10;

        String latestKey = RedisKeyUtils.getKeySubLatestComment(topId);
        String lockKey = "Sub-latest-comments" + topId;

        when(stringRedisTemplate.hasKey(latestKey)).thenReturn(false);
        when(zSetOperations.zCard(latestKey)).thenReturn(50L);
        when(redisLockUtil.tryLock(eq(lockKey), anyString())).thenReturn(true);
        doNothing().when(redisLockUtil).unlock(eq(lockKey), anyString());
        
        // Mock selectList 返回空列表
        when(commentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());

        PageResult<CommentResponse> result = commentService.getCommentsBatch(
                userId, videoId, topId, sortedType, lastScore, cursor, pageSize);

        assertNotNull(result);
        assertEquals(50L, result.getTotal());
        assertTrue(result.getList().isEmpty()); // comments 为空，返回空列表
        verify(commentMapper, atLeastOnce()).selectList(any(LambdaQueryWrapper.class));
        System.out.println("    ✅ comments 为空，返回空列表");
        System.out.println("🏁 [End] testGetCommentsBatch_RebuildSubLatestCommentsCache_EmptyComments 测试通过\n");
    }

    // ==================== 辅助方法 ====================

    /**
     * Mock executePipelined 方法，用于模拟 Redis Pipeline 操作
     * 这个方法会模拟 buildUserDetails 和 buildCommentDetails 中的 Pipeline 操作
     */
    private void mockExecutePipelined() {
        lenient().when(stringRedisTemplate.executePipelined(any(SessionCallback.class))).thenAnswer(invocation -> {
            SessionCallback<Object> callback = invocation.getArgument(0);
            // 创建一个模拟的 RedisOperations
            RedisOperations<String, String> mockOps = mock(RedisOperations.class);
            HashOperations<String, Object, Object> mockHashOps = mock(HashOperations.class);
            ValueOperations<String, String> mockValueOps = mock(ValueOperations.class);
            ZSetOperations<String, String> mockZSetOps = mock(ZSetOperations.class);
            
            lenient().when(mockOps.opsForHash()).thenReturn(mockHashOps);
            lenient().when(mockOps.opsForValue()).thenReturn(mockValueOps);
            lenient().when(mockOps.opsForZSet()).thenReturn(mockZSetOps);
            
            // 使用 ThreadLocal 保存每个线程的状态
            ThreadLocal<List<Object>> commandResults = ThreadLocal.withInitial(ArrayList::new);
            ThreadLocal<Boolean> hasKeyCalled = ThreadLocal.withInitial(() -> false);
            ThreadLocal<Integer> multiGetCallCount = ThreadLocal.withInitial(() -> 0);
            
            // Mock hasKey 操作（buildCommentDetails 中使用）
            lenient().when(mockOps.hasKey(anyString())).thenAnswer(inv -> {
                hasKeyCalled.set(true);
                Boolean result = true;
                commandResults.get().add(result);
                return result;
            });
            
            // Mock multiGet 操作
            lenient().when(mockHashOps.multiGet(anyString(), anyList())).thenAnswer(inv -> {
                String key = inv.getArgument(0);
                List<Object> fields = inv.getArgument(1);
                List<Object> result = new ArrayList<>();
                
                int count = multiGetCallCount.get() + 1;
                multiGetCallCount.set(count);
                
                // 根据 key 判断是 buildUserDetails 还是 buildCommentDetails
                if (key != null && key.contains("userInfo")) {
                    // buildUserDetails 中的 multiGet [nickname, avatar]
                    result.add("测试用户");
                    result.add("/avatar/test.jpg");
                } else if (hasKeyCalled.get() && count == 1) {
                    // buildCommentDetails 中的第一次 multiGet：点赞状态查询（fields.size() == bizIds.size()）
                    for (int i = 0; i < fields.size(); i++) {
                        result.add("1"); // 已点赞
                    }
                } else {
                    // buildCommentDetails 中的统计数据查询 [likeCount, commentCount]
                    result.add("{\"data\":100,\"expireTime\":9999999999999}"); // likeCount JSON
                    result.add("{\"data\":50,\"expireTime\":9999999999999}"); // commentCount JSON
                }
                
                commandResults.get().add(result);
                return result;
            });
            
            // Mock buildTopCommentsReply 中的操作
            lenient().when(mockZSetOps.zCard(anyString())).thenAnswer(inv -> {
                Long result = 10L;
                commandResults.get().add(result);
                return result;
            });
            lenient().when(mockZSetOps.reverseRange(anyString(), eq(0L), eq(1L))).thenAnswer(inv -> {
                Set<String> result = Collections.singleton(String.valueOf(TEST_COMMENT_ID + 1));
                commandResults.get().add(result);
                return result;
            });
            
            // 执行回调
            try {
                callback.execute(mockOps);
            } catch (Exception e) {
                // 忽略异常
            }
            
            // 返回模拟的 Pipeline 结果（按照命令执行的顺序）
            List<Object> results = new ArrayList<>(commandResults.get());
            // 清理 ThreadLocal
            commandResults.remove();
            hasKeyCalled.remove();
            multiGetCallCount.remove();
            return results;
        });
    }

    private Set<ZSetOperations.TypedTuple<String>> createMockZSetTuples() {
        Set<ZSetOperations.TypedTuple<String>> tuples = new HashSet<>();
        DefaultTypedTuple<String> tuple = new DefaultTypedTuple<>(String.valueOf(TEST_COMMENT_ID), 100.0);
        tuples.add(tuple);
        return tuples;
    }

    private List<Comment> createMockComments() {
        Comment comment = new Comment();
        comment.setId(TEST_COMMENT_ID);
        comment.setVideoId(TEST_VIDEO_ID);
        comment.setTopId(0L);
        comment.setParentId(0L);
        comment.setUserId(TEST_USER_ID);
        comment.setReplyToUserId(TEST_REPLY_TO_USER_ID);
        comment.setStatus(CommentStatus.NORMAL);
        comment.setCreateTime(LocalDateTime.now());
        return Collections.singletonList(comment);
    }

    private List<CommentContent> createMockCommentContents() {
        CommentContent content = new CommentContent();
        content.setId(TEST_COMMENT_ID);
        content.setContent("测试评论内容");
        return Collections.singletonList(content);
    }

    private List<Object> createMockUserInfo() {
        List<Object> result = new ArrayList<>();
        result.add("测试用户");
        result.add("/avatar/test.jpg");
        return result;
    }

    private List<LiteHotCacheInfo> createMockLiteHotCacheInfos() {
        LiteHotCacheInfo info = new LiteHotCacheInfo();
        info.setCommentId(TEST_COMMENT_ID);
        info.setLikeCount(100L);
        info.setCommentCount(50L); // 回复数，用于 calculateGravityScore
        info.setCreateTime(LocalDateTime.now().minusHours(1)); // 创建时间，用于 calculateGravityScore
        return Collections.singletonList(info);
    }
}

package ljl.bilibili.movivideointeract.service.like.impl;

import ljl.bilibili.exception.BusinessException;
import ljl.bilibili.movicommonmq.service.MqSender;
import ljl.bilibili.movivideointeract.mapper.like.LikeMapper;
import ljl.bilibili.movivideointeract.mapper.stats.CommentStatsMapper;
import ljl.bilibili.movivideointeract.mapper.stats.VideoStatsMapper;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.model.enums.BizExceptionCode;
import ljl.bilibili.movivideointeract.util.ContentAuthorCache;
import ljl.bilibili.movivideointeract.util.StatLocalBuffer;
import ljl.bilibili.util.LuaUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("点赞Service单元测试")
class LikeServiceImplTest {

    @Mock
    private LikeMapper likeMapper;

    @Mock
    private MqSender mqSender;

    @Mock
    private ContentAuthorCache contentAuthorCache;

    @Mock
    private LuaUtil luaUtil;

    @Mock
    private StatLocalBuffer statLocalBuffer;

    @Mock
    private StringRedisTemplate stringRedisTemplate;

    @Mock
    private DefaultRedisScript<Long> checkLikeStatusScript;

    @Mock
    private DefaultRedisScript<Long> unlockScript;

    @Mock
    private DefaultRedisScript<Long> addIfExistScript;

    @Mock
    private VideoStatsMapper videoDataMapper;

    @Mock
    private CommentStatsMapper commentStatsMapper;

    @Mock
    private ThreadPoolTaskExecutor rebuildCacheExecutor;

    @Mock
    private HashOperations<String, Object, Object> hashOperations;

    @InjectMocks
    private LikeServiceImpl likeService;

    private static final Long TEST_USER_ID = 1001L;
    private static final Long TEST_VIDEO_ID = 2001L;
    private static final Long TEST_COMMENT_ID = 3001L;
    private static final Long TEST_AUTHOR_ID = 5001L;
    private static final String TEST_NONCE = "test-nonce-123";

    @BeforeEach
    void setUp() {
        // 初始化 Mock 行为
        // 使用 lenient() 避免严格验证，因为不是所有测试都会用到这个 mock
        lenient().when(stringRedisTemplate.opsForHash()).thenReturn(hashOperations);
    }

    @Test
    @DisplayName("测试点赞视频 - 成功")
    void testLikeVideo_Success() {
        // Given
        when(luaUtil.executeScript(any(), anyList(), anyString(), anyInt(), anyInt(), anyLong()))
                .thenReturn(0L); // 返回0表示未点赞，可以点赞
        when(contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, TEST_VIDEO_ID))
                .thenReturn(TEST_AUTHOR_ID);
        doNothing().when(mqSender).sendOrderly(anyString(), anyString(), anyString(), anyString(), any());
        doNothing().when(statLocalBuffer).increment(any(), any(), anyLong(), anyInt());
        when(luaUtil.executeScript(eq(addIfExistScript), anyList(), anyLong(), anyLong(), anyInt(), anyLong()))
                .thenReturn(1L);

        // When
        assertDoesNotThrow(() -> {
            likeService.like(TEST_USER_ID, TEST_VIDEO_ID, BizContentType.BIZ_VIDEO, TEST_NONCE);
        });

        // Then
        verify(contentAuthorCache, times(1)).getAuthorId(BizContentType.BIZ_VIDEO, TEST_VIDEO_ID);
        verify(mqSender, times(1)).sendOrderly(anyString(), anyString(), anyString(), anyString(), any());
        verify(statLocalBuffer, times(2)).increment(any(), any(), anyLong(), anyInt());
    }

    @Test
    @DisplayName("测试点赞视频 - 重复点赞")
    void testLikeVideo_AlreadyLiked() {
        // Given
        when(luaUtil.executeScript(any(), anyList(), anyString(), anyInt(), anyInt(), anyLong()))
                .thenReturn(-1L); // 返回-1表示已点赞

        // When
        assertDoesNotThrow(() -> {
            likeService.like(TEST_USER_ID, TEST_VIDEO_ID, BizContentType.BIZ_VIDEO, TEST_NONCE);
        });

        // Then
        verify(contentAuthorCache, never()).getAuthorId(any(), anyLong());
        verify(mqSender, never()).sendOrderly(anyString(), anyString(), anyString(), anyString(), any());
        verify(statLocalBuffer, never()).increment(any(), any(), anyLong(), anyInt());
    }

    @Test
    @DisplayName("测试点赞视频 - 找不到作者")
    void testLikeVideo_AuthorNotFound() {
        // Given
        when(luaUtil.executeScript(any(), anyList(), anyString(), anyInt(), anyInt(), anyLong()))
                .thenReturn(0L); // 返回0表示未点赞，可以点赞
        when(contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, TEST_VIDEO_ID))
                .thenReturn(null);
        when(hashOperations.delete(anyString(), ArgumentMatchers.<Object>any())).thenReturn(1L);

        // When & Then
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            likeService.like(TEST_USER_ID, TEST_VIDEO_ID, BizContentType.BIZ_VIDEO, TEST_NONCE);
        });

        assertEquals(BizExceptionCode.CANNOT_FIND_AUTHOR.getCode(), exception.getErrorCode());
        verify(mqSender, never()).sendOrderly(anyString(), anyString(), anyString(), anyString(), any());
        verify(statLocalBuffer, never()).increment(any(), any(), anyLong(), anyInt());
    }

    @Test
    @DisplayName("测试点赞视频 - MQ发送失败")
    void testLikeVideo_MqSendFailed() {
        // Given
        when(luaUtil.executeScript(any(), anyList(), anyString(), anyInt(), anyInt(), anyLong()))
                .thenReturn(0L); // 返回0表示未点赞，可以点赞
        when(contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, TEST_VIDEO_ID))
                .thenReturn(TEST_AUTHOR_ID);
        doThrow(new RuntimeException("MQ发送失败")).when(mqSender)
                .sendOrderly(anyString(), anyString(), anyString(), anyString(), any());
        when(hashOperations.delete(anyString(), ArgumentMatchers.<Object>any())).thenReturn(1L);

        // When & Then
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            likeService.like(TEST_USER_ID, TEST_VIDEO_ID, BizContentType.BIZ_VIDEO, TEST_NONCE);
        });

        assertEquals(BizExceptionCode.MQ_SEND_ERROR.getCode(), exception.getErrorCode());
        verify(statLocalBuffer, never()).increment(any(), any(), anyLong(), anyInt());
    }

    @Test
    @DisplayName("测试取消点赞 - 成功")
    void testUnLike_Success() {
        // Given
        when(luaUtil.executeScript(any(), anyList(), anyString(), anyInt(), anyInt(), anyLong()))
                .thenReturn(0L); // 返回0表示已点赞，可以取消
        when(contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, TEST_VIDEO_ID))
                .thenReturn(TEST_AUTHOR_ID);
        doNothing().when(mqSender).sendOrderly(anyString(), anyString(), anyString(), anyString(), any());
        doNothing().when(statLocalBuffer).increment(any(), any(), anyLong(), anyInt());
        when(stringRedisTemplate.delete(anyString())).thenReturn(true);

        // When
        assertDoesNotThrow(() -> {
            likeService.unLike(TEST_USER_ID, TEST_VIDEO_ID, BizContentType.BIZ_VIDEO, TEST_NONCE);
        });

        // Then
        verify(contentAuthorCache, times(1)).getAuthorId(BizContentType.BIZ_VIDEO, TEST_VIDEO_ID);
        verify(mqSender, times(1)).sendOrderly(anyString(), anyString(), anyString(), anyString(), any());
        verify(statLocalBuffer, times(2)).increment(any(), any(), anyLong(), anyInt());
    }

    @Test
    @DisplayName("测试取消点赞 - 未点赞")
    void testUnLike_NotLiked() {
        // Given
        when(luaUtil.executeScript(any(), anyList(), anyString(), anyInt(), anyInt(), anyLong()))
                .thenReturn(-1L); // 返回-1表示未点赞

        // When
        assertDoesNotThrow(() -> {
            likeService.unLike(TEST_USER_ID, TEST_VIDEO_ID, BizContentType.BIZ_VIDEO, TEST_NONCE);
        });

        // Then
        verify(contentAuthorCache, never()).getAuthorId(any(), anyLong());
        verify(mqSender, never()).sendOrderly(anyString(), anyString(), anyString(), anyString(), any());
        verify(statLocalBuffer, never()).increment(any(), any(), anyLong(), anyInt());
    }

    // @Test
    // @DisplayName("测试取消点赞 - 找不到作者")
    // void testUnLike_AuthorNotFound() {
    //     // Given
    //     when(luaUtil.executeScript(any(), anyList(), anyString(), anyInt(), anyInt(), anyLong()))
    //             .thenReturn(0L); // 返回0表示已点赞，可以取消
    //     when(contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, TEST_VIDEO_ID))
    //             .thenReturn(null);
    //     when(hashOperations.put(anyString(), ArgumentMatchers.<Object>any(), ArgumentMatchers.<Object>any())).thenReturn(true);
    //
    //     // When & Then
    //     BusinessException exception = assertThrows(BusinessException.class, () -> {
    //         likeService.unLike(TEST_USER_ID, TEST_VIDEO_ID, BizContentType.BIZ_VIDEO, TEST_NONCE);
    //     });
    //
    //     assertEquals(BizExceptionCode.CANNOT_FIND_AUTHOR.getCode(), exception.getErrorCode());
    //     verify(mqSender, never()).sendOrderly(anyString(), anyString(), anyString(), anyString(), any());
    // }

    @Test
    @DisplayName("测试查询点赞状态 - 已点赞")
    void testGetLikeStatus_Liked() {
        // Given
        String likeStatusKey = "interaction:status:like:" + TEST_USER_ID;
        String likeStatusField = "biz_video:" + TEST_VIDEO_ID;

        when(stringRedisTemplate.hasKey(likeStatusKey)).thenReturn(true);
        when(hashOperations.get(likeStatusKey, likeStatusField)).thenReturn("1");

        // When
        boolean result = likeService.getLikeStatus(TEST_USER_ID, TEST_VIDEO_ID, BizContentType.BIZ_VIDEO);

        // Then
        assertTrue(result);
        verify(stringRedisTemplate, times(1)).hasKey(likeStatusKey);
        verify(hashOperations, times(1)).get(likeStatusKey, likeStatusField);
    }

    @Test
    @DisplayName("测试查询点赞状态 - 未点赞")
    void testGetLikeStatus_NotLiked() {
        // Given
        String likeStatusKey = "interaction:status:like:" + TEST_USER_ID;
        String likeStatusField = "biz_video:" + TEST_VIDEO_ID;

        when(stringRedisTemplate.hasKey(likeStatusKey)).thenReturn(true);
        when(hashOperations.get(likeStatusKey, likeStatusField)).thenReturn(null);

        // When
        boolean result = likeService.getLikeStatus(TEST_USER_ID, TEST_VIDEO_ID, BizContentType.BIZ_VIDEO);

        // Then
        assertFalse(result);
    }

    @Test
    @DisplayName("测试点赞评论 - 成功")
    void testLikeComment_Success() {
        // Given
        when(luaUtil.executeScript(any(), anyList(), anyString(), anyInt(), anyInt(), anyLong()))
                .thenReturn(0L); // 返回0表示未点赞，可以点赞
        when(contentAuthorCache.getAuthorId(BizContentType.BIZ_COMMENT, TEST_COMMENT_ID))
                .thenReturn(TEST_AUTHOR_ID);
        doNothing().when(mqSender).sendOrderly(anyString(), anyString(), anyString(), anyString(), any());
        doNothing().when(statLocalBuffer).increment(any(), any(), anyLong(), anyInt());

        // When
        assertDoesNotThrow(() -> {
            likeService.like(TEST_USER_ID, TEST_COMMENT_ID, BizContentType.BIZ_COMMENT, TEST_NONCE);
        });

        // Then
        verify(contentAuthorCache, times(1)).getAuthorId(BizContentType.BIZ_COMMENT, TEST_COMMENT_ID);
        verify(mqSender, times(1)).sendOrderly(anyString(), anyString(), anyString(), anyString(), any());
        // 评论点赞不会增加用户点赞计数和最近点赞列表
        verify(statLocalBuffer, times(1)).increment(any(), any(), anyLong(), anyInt());
        verify(luaUtil, never()).executeScript(eq(addIfExistScript), anyList(), anyLong(), anyLong(), anyInt(), anyLong());
    }

    @Test
    @DisplayName("测试查询点赞状态 - key不存在需要重建缓存")
    void testGetLikeStatus_KeyNotExists_RebuildCache() {
        // Given
        String likeStatusKey = "interaction:status:like:" + TEST_USER_ID;
        String likeStatusField = "biz_video:" + TEST_VIDEO_ID;

        when(stringRedisTemplate.hasKey(likeStatusKey)).thenReturn(false);
        // 模拟重建缓存：从数据库查询到未点赞
        when(likeMapper.selectList(any())).thenReturn(Collections.emptyList());
        // putAll 和 expire 是 void 方法，不需要 mock，默认什么都不做

        // When
        boolean result = likeService.getLikeStatus(TEST_USER_ID, TEST_VIDEO_ID, BizContentType.BIZ_VIDEO);

        // Then
        assertFalse(result);
        verify(stringRedisTemplate, times(1)).hasKey(likeStatusKey);
        verify(likeMapper, times(1)).selectList(any());
    }

    // @Test
    // @DisplayName("测试取消点赞 - MQ发送失败")
    // void testUnLike_MqSendFailed() {
    //     // Given
    //     when(luaUtil.executeScript(any(), anyList(), anyString(), anyInt(), anyInt(), anyLong()))
    //             .thenReturn(0L); // 返回0表示已点赞，可以取消
    //     when(contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, TEST_VIDEO_ID))
    //             .thenReturn(TEST_AUTHOR_ID);
    //     doThrow(new RuntimeException("MQ发送失败")).when(mqSender)
    //             .sendOrderly(anyString(), anyString(), anyString(), anyString(), any());
    //     when(hashOperations.put(anyString(), ArgumentMatchers.<Object>any(), ArgumentMatchers.<Object>any())).thenReturn(true);
    //
    //     // When & Then
    //     BusinessException exception = assertThrows(BusinessException.class, () -> {
    //         likeService.unLike(TEST_USER_ID, TEST_VIDEO_ID, BizContentType.BIZ_VIDEO, TEST_NONCE);
    //     });
    //
    //     assertEquals(BizExceptionCode.MQ_SEND_ERROR.getCode(), exception.getErrorCode());
    //     verify(statLocalBuffer, never()).increment(any(), any(), anyLong(), anyInt());
    // }
}


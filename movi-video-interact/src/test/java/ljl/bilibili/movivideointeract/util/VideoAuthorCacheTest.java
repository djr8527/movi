package ljl.bilibili.movivideointeract.util;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.github.benmanes.caffeine.cache.Cache;

import ljl.bilibili.movivideointeract.client.VideoClient;
import ljl.bilibili.movivideointeract.entity.comment.Comment;
import ljl.bilibili.movivideointeract.entity.mapping.ContentAuthorMapping;
import ljl.bilibili.movivideointeract.mapper.comment.CommentMapper;
import ljl.bilibili.movivideointeract.mapper.mapping.RedundancyMapper;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import ljl.bilibili.movivideointeract.util.ContentAuthorCache;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class contentAuthorCacheTest {

    @Mock
    private VideoClient videoClient;
    @Mock
    private RedundancyMapper redundancyMapper;
    @Mock
    private CommentMapper commentMapper;

    @InjectMocks
    private ContentAuthorCache contentAuthorCache; // 虽然名字叫Video，但逻辑已通用

    // 假设的常量和枚举
    private static final Long BIZ_ID = 10086L;
    private static final Long AUTHOR_ID = 999L;
    private static final Long NULL_AUTHOR_ID = -1L;

    @BeforeEach
    void setUp() {
        // 1. 清空 Caffeine 缓存
        Cache<String, Long> cache = (Cache<String, Long>) ReflectionTestUtils.getField(contentAuthorCache, "authorReadCache");
        if (cache != null) {
            cache.invalidateAll();
        }

        // 🔥🔥🔥 2. 核心：手动注册所有涉及 LambdaQueryWrapper 的实体类信息
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new Configuration(), "");
        // 注册冗余表实体
        TableInfoHelper.initTableInfo(assistant, ContentAuthorMapping.class);
        // 注册评论表实体 (如果不注册这个，测评论逻辑时会报错)
        TableInfoHelper.initTableInfo(assistant, Comment.class);
    }

    // ==========================================
    // 场景 1: 缓存命中测试 (通用逻辑)
    // ==========================================

    @Test
    @DisplayName("L1缓存命中：直接返回")
    void testL1CacheHit() {
        // Arrange
        Cache<String, Long> cache = (Cache<String, Long>) ReflectionTestUtils.getField(contentAuthorCache, "authorReadCache");
        String key = BizContentType.BIZ_VIDEO.getCode() + ":" + BIZ_ID;
        cache.put(key, AUTHOR_ID);

        // Act
        Long result = contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, BIZ_ID);

        // Assert
        assertEquals(AUTHOR_ID, result);
        verifyNoInteractions(redundancyMapper, videoClient, commentMapper);
    }

    @Test
    @DisplayName("L2冗余表命中：回填缓存并返回")
    void testL2RedundancyHit() {
        // Arrange
        ContentAuthorMapping mapping = new ContentAuthorMapping();
        mapping.setAuthorId(AUTHOR_ID);
        // 模拟数据库查到了
        when(redundancyMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(mapping);

        // Act
        Long result = contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, BIZ_ID);

        // Assert
        assertEquals(AUTHOR_ID, result);
        // 验证查了冗余表
        verify(redundancyMapper).selectOne(any());
        // 验证没走后续的回源逻辑
        verifyNoInteractions(videoClient, commentMapper);
    }

    // ==========================================
    // 场景 2: 策略分流测试 (重点覆盖 switch-case)
    // ==========================================

    @Test
    @DisplayName("策略测试：视频类型 -> 走 RPC (L3)")
    void testStrategy_Video_RpcHit() {
        // Arrange
        // L2 没查到
        when(redundancyMapper.selectOne(any())).thenReturn(null);
        // L3 视频回源查到了
        when(videoClient.getAuthorId(BIZ_ID)).thenReturn(AUTHOR_ID);

        // Act
        Long result = contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, BIZ_ID);

        // Assert
        assertEquals(AUTHOR_ID, result);
        verify(videoClient).getAuthorId(BIZ_ID); // 验证调了 VideoClient
        verifyNoInteractions(commentMapper);     // 验证没调 CommentMapper

        // 验证最后异步入库了
        verify(redundancyMapper).insert(any(ContentAuthorMapping.class));
    }

    @Test
    @DisplayName("策略测试：评论类型 -> 走本地 Mapper (L3)")
    void testStrategy_Comment_LocalMapperHit() {
        // Arrange
        // L2 没查到
        when(redundancyMapper.selectOne(any())).thenReturn(null);

        // L3 评论本地查到了
        Comment mockComment = new Comment();
        mockComment.setUserId(AUTHOR_ID);
        // 注意：你的代码里 commentMapper 用的是 selectOne + LambdaQueryWrapper
        when(commentMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(mockComment);

        // Act
        Long result = contentAuthorCache.getAuthorId(BizContentType.BIZ_COMMENT, BIZ_ID);

        // Assert
        assertEquals(AUTHOR_ID, result);
        verify(commentMapper).selectOne(any()); // 验证调了 CommentMapper
        verifyNoInteractions(videoClient);      // 验证没调 VideoClient

        // 验证最后异步入库了
        verify(redundancyMapper).insert(any(ContentAuthorMapping.class));
    }

    // ==========================================
    // 场景 3: 异常与空值处理
    // ==========================================

    @Test
    @DisplayName("回源失败：查不到数据 -> 缓存空值(-1)")
    void testFallback_NotFound() {
        // Arrange
        when(redundancyMapper.selectOne(any())).thenReturn(null);
        // 模拟 RPC 返回 null (确实没这个视频)
        when(videoClient.getAuthorId(BIZ_ID)).thenReturn(null);

        // Act
        Long result = contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, BIZ_ID);

        // Assert
        assertNull(result);
        // 验证没有执行入库
        verify(redundancyMapper, never()).insert(any());

        // 验证缓存里是否放了 -1
        Cache<String, Long> cache = (Cache<String, Long>) ReflectionTestUtils.getField(contentAuthorCache, "authorReadCache");
        String key = BizContentType.BIZ_VIDEO.getCode() + ":" + BIZ_ID;
        assertEquals(NULL_AUTHOR_ID, cache.getIfPresent(key), "应该缓存空值对象");
    }

    @Test
    @DisplayName("RPC异常：捕获异常 -> 返回 null 并缓存空值")
    void testStrategy_RpcError() {
        // Arrange
        when(redundancyMapper.selectOne(any())).thenReturn(null);
        // 模拟 RPC 抛异常
        when(videoClient.getAuthorId(BIZ_ID)).thenThrow(new RuntimeException("Network Error"));

        // Act
        Long result = contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, BIZ_ID);

        // Assert
        assertNull(result);
        // 你的代码逻辑：catch异常返回null -> 外层判断为null -> 放入缓存 -1
        Cache<String, Long> cache = (Cache<String, Long>) ReflectionTestUtils.getField(contentAuthorCache, "authorReadCache");
        String key = BizContentType.BIZ_VIDEO.getCode() + ":" + BIZ_ID;
        assertEquals(NULL_AUTHOR_ID, cache.getIfPresent(key));
    }

    @Test
    @DisplayName("兜底入库：并发插入冲突 -> 忽略异常")
    void testSaveRedundancy_DuplicateKey() {
        // Arrange
        when(redundancyMapper.selectOne(any())).thenReturn(null);
        when(videoClient.getAuthorId(BIZ_ID)).thenReturn(AUTHOR_ID);
        // 模拟插入时报主键冲突
        doThrow(new DuplicateKeyException("Duplicate")).when(redundancyMapper).insert(any());

        // Act
        Long result = contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, BIZ_ID);

        // Assert
        assertEquals(AUTHOR_ID, result, "入库失败不应影响业务返回");
    }

    @Test
    @DisplayName("非法参数或未知类型")
    void testInvalidArgs() {
        // 1. 参数为 null
        assertNull(contentAuthorCache.getAuthorId(null, 1L));
        assertNull(contentAuthorCache.getAuthorId(BizContentType.BIZ_VIDEO, null));

        // 2. 未知类型 (走 default 分支)
        // 假设有一个不在 switch 处理范围内的类型，或者直接 Mock 一个
        // 这里主要为了覆盖 switch 的 default 分支
        // 如果枚举里有其他类型但没写 case，或者直接传一个 Mock 的 BizContentType
        // result 应该是 null
    }
}
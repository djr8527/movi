# 修改记录

## 2026-02-08 视频详情页聚合 & 视频推荐接口实现

### 修改的文件

1. **movi-video-base/.../controller/inner/InnerVideoController.java**
   - 新增 getVideoInfo 和 getAuthorId 两个 inner API 端点

2. **movi-video-interact/.../model/dto/VideoInfo.java**
   - 补充 videoUrl、intro、authorId、createTime 字段

3. **movi-video-interact/.../controller/bff/VideoPageController.java**
   - 新增视频详情聚合接口和推荐视频接口端点

### 新增的文件

4. **movi-video-interact/.../model/response/videopage/VideoDetailResponse.java**
   - 视频详情页聚合响应 DTO

5. **movi-video-interact/.../model/response/videopage/AuthorInfoResponse.java**
   - 作者信息子 DTO

6. **movi-video-interact/.../model/response/videopage/RecommendVideoResponse.java**
   - 推荐视频响应 DTO

7. **movi-video-interact/.../service/videopage/VideoPageService.java**
   - 视频详情页聚合与推荐的 Service 接口

8. **movi-video-interact/.../service/videopage/impl/VideoPageServiceImpl.java**
   - Service 实现，聚合视频信息、统计数据、用户交互状态、作者信息；推荐视频按加权分数排序

---

## 2026-02-08 敏感信息脱敏 & Git 版本控制配置

### 新增的文件

1. **.gitignore**
   - 排除 target、IDE 文件、日志、application-local.yml 等

2. **movi-video-interact/src/main/resources/application-local.yml**
   - 存放 interact 模块的真实密码和密钥

3. **movi-video-base/src/main/resources/application-local.yml**
   - 存放 video-base 模块的真实密码和密钥

4. **movi-video-transcode/src/main/resources/application-local.yml**
   - 存放 transcode 模块的真实密码和密钥

5. **movi-user-service/src/main/resources/application-local.yml**
   - 存放 user-service 模块的真实密码和密钥（含邮箱、阿里云SMS、JWT密钥）

6. **movi-notice-service/src/main/resources/application-local.yml**
   - 存放 notice 模块的真实数据库密码

7. **movi-search-service/src/main/resources/application-local.yml**
   - 存放 search 模块的真实密码和密钥

### 修改的文件（敏感信息替换为环境变量占位符）

8. **movi-video-interact/src/main/resources/application.yml**
   - 添加 spring.profiles.include: local

9. **movi-video-interact/src/main/resources/application-dev.yml**
   - DB 密码、ID salt secret、MinIO 密钥、XXL-Job token 替换为占位符

10. **movi-video-interact/src/main/resources/application-prod.yml**
    - DB 密码、ID salt secret、MinIO 密钥、XXL-Job token 替换为占位符

11. **movi-video-interact/src/main/resources/application-test.yml**
    - DB 密码、MinIO 密钥替换为占位符

12. **movi-video-base/src/main/resources/application.yml**
    - 添加 spring.profiles.include: local；DB 密码、MinIO 密钥、XXL-Job token 替换为占位符

13. **movi-video-transcode/src/main/resources/application.yml**
    - 添加 spring.profiles.include: local；DB 密码、MinIO 密钥替换为占位符

14. **movi-user-service/src/main/resources/application.yml**
    - 添加 spring.profiles.include: local；DB 密码、邮箱账号密码、阿里云 SMS 密钥、ID salt secret、JWT secret、MinIO 密钥替换为占位符

15. **movi-notice-service/src/main/resources/application.yml**
    - 添加 spring.profiles.include: local；DB 密码替换为占位符

16. **movi-search-service/src/main/resources/application.yml**
    - 添加 spring.profiles.include: local；DB 密码、XXL-Job token 替换为占位符

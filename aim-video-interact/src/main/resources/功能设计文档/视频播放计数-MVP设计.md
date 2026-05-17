# 视频播放计数与历史记录 - MVP 程序需求文档

> **文档目的**：用于快速跑通视频播放计数与历史记录功能的最小可行版本（MVP），对齐产品、前端、后端的实现范围和接口细节，并预留后续优化方向。

---

## 1. 背景与目标

**1.1 背景说明**

- 业务场景与痛点：
  - 视频平台需要统计视频播放量，作为内容热度和推荐算法的核心指标。
  - 用户需要查看自己的观看历史，方便回顾和继续观看。
  - 高并发场景下，直接写库会导致数据库压力过大，需要聚合缓冲机制。
  - 需要防止恶意刷播放量，保证数据真实性。
- 相关上下游系统：
  - 依赖用户中心获取用户信息（userId）。
  - 依赖视频中心获取视频信息（videoId）。
  - 与推荐系统协同，播放量数据影响推荐排序。

**1.2 MVP 目标**

- **业务目标（MVP）**：
  - 支持用户播放视频时上报播放事件，实现播放量的有效统计（含防刷机制）。
  - 支持登录用户查看自己的观看历史列表。
- **技术目标（MVP）**：
  - 完成核心接口和数据库表设计，可在测试环境端到端跑通"上报播放 + 查询历史"流程。
  - 复用现有 `StatLocalBuffer` 组件实现高性能计数聚合。
  - 使用 Redis ZSet 缓存历史记录，异步持久化到 MySQL。

---

## 2. 范围说明（核心功能 vs 可选功能）

**2.1 核心功能（MVP 必须实现）**

- 功能 F1（核心）：播放上报接口
  - 用户播放视频时调用，上报播放事件。
- 功能 F2（核心）：播放量防刷
  - 同一用户在同一视频下，6 小时内重复播放仅计 1 次有效播放量。
- 功能 F3（核心）：播放量聚合写入
  - 利用 `StatLocalBuffer` 本地缓冲，定时批量刷入 Redis，避免高并发击穿 DB。
- 功能 F4（核心）：历史记录缓存
  - 登录用户播放视频时，将记录写入 Redis ZSet，按时间倒序保留最近 100 条。
- 功能 F5（核心）：历史记录持久化
  - 异步将历史记录写入 MySQL，采用 Upsert 策略。
- 功能 F6（核心）：查询历史记录列表
  - 支持分页查询用户的观看历史。
- 功能 F7（核心）：观看进度记录与续播
  - 记录用户观看到视频的哪个时间点，支持续播功能。
  - 上报播放时携带 `progress` 参数，查询历史时返回进度信息。
- 功能 F8（核心）：删除历史记录
  - 用户可删除单条历史记录，或清空全部历史记录。
- 功能 F9（核心）：播放量实时查询
  - 在视频详情页实时展示播放量，从 Redis 缓存读取。

**2.2 可选/延伸功能（后续迭代）**

- 功能 O1（可选）：未登录用户历史记录
  - 使用设备指纹或 LocalStorage 存储未登录用户历史。
- 功能 O2（可选）：批量获取多个视频的播放量
  - 首页或列表页批量展示多个视频的播放量。
- 功能 O3（可选）：播放量排行榜
  - 按播放量排序的热门视频榜单。

---

## 3. 角色与用例简表

**3.1 角色定义**

- 角色 R1：`Guest`（未登录用户）
  - 可观看视频，产生播放量计数，但不记录个人历史。
- 角色 R2：`User`（登录用户）
  - 可观看视频，产生播放量计数，同时记录个人历史。

**3.2 核心用例简表**

| 用例 ID | 角色  | 场景描述（1～2 句）                         | 是否属于 MVP |
|--------|-------|-------------------------------------------|-------------|
| UC-01  | User  | 用户播放视频，上报播放事件（含观看进度）     | 是          |
| UC-02  | User  | 用户在个人中心查看观看历史列表               | 是          |
| UC-03  | Guest | 未登录用户播放视频，仅产生播放量计数         | 是          |
| UC-04  | User  | 用户删除单条历史记录                         | 是          |
| UC-05  | User  | 用户清空全部历史记录                         | 是          |
| UC-06  | User  | 用户进入视频详情页，查看视频播放量           | 是          |
| UC-07  | User  | 用户获取某视频的观看进度，实现续播           | 是          |
| UC-08  | Guest | 未登录用户查看视频播放量                     | 是          |

---

## 4. 接口规范总则（前后端统一规范）

### 4.1 通用约定

- **协议与风格**
  - 接口风格：RESTful，使用 HTTP/HTTPS。
  - 版本号：统一前缀 `/api/v1`。
  - 字段命名：统一使用 `camelCase`（JSON），数据库字段使用 `snake_case`。

- **统一响应结构**

```json
{
  "code": 0,
  "message": "OK",
  "data": {}
}
```

- **字段含义**
  - `code`：`0` 成功，非 0 失败（对应具体错误码）
  - `message`：错误或提示信息
  - `data`：实际业务数据

- **HTTP 状态码使用规范**
  - `200`：请求成功（业务成功/失败由 `code` 区分）
  - `401`：未登录/鉴权失败
  - `500`：服务内部错误

- **通用请求头**
  - `Authorization`: `Bearer <token>`（JWT 鉴权）
  - `X-Request-Id`: 请求链路 ID

- **分页约定**
  - 请求参数：`pageNum`（页码，>=1，默认 1）、`pageSize`（每页大小，1～100，默认 20）
  - 响应结构：

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "list": [],
    "pageNum": 1,
    "pageSize": 20,
    "total": 0
  }
}
```

- **时间/日期格式**
  - 统一返回 `yyyy-MM-dd HH:mm:ss` 格式字符串

### 4.2 通用字段约定

- 通用主键字段：`id`，类型 `BIGINT`（雪花算法）
- 通用审计字段：`createTime`、`updateTime`
- 软删除字段（如需要）：`isDeleted`（0 未删除，1 已删除）

---

## 5. 数据库设计（仅 MVP 必需）

### 5.1 表设计总览

| 表名              | 用途简述                    | 是否核心(MVP) | 备注                          |
|-------------------|----------------------------|--------------|-------------------------------|
| t_video_history   | 存储用户视频观看历史记录     | 是           | 支持 Upsert 更新观看时间       |

### 5.2 核心表结构

#### 表：`t_video_history`（是否核心：是）

**用途说明**

- 存储登录用户的视频观看历史记录，记录用户何时观看了哪个视频。
- 冗余存储视频快照信息，避免查询时关联视频表，提升查询性能。

**字段设计**

| 字段名       | 类型          | PK | 唯一 | 可空 | 默认值            | 说明                              |
|-------------|---------------|----|------|------|-------------------|-----------------------------------|
| id          | BIGINT        | 是 | 是   | 否   | 雪花算法          | 主键 ID                           |
| user_id     | BIGINT        | 否 | 否   | 否   | -                 | 用户 ID                           |
| video_id    | BIGINT        | 否 | 否   | 否   | -                 | 视频 ID                           |
| video_title | VARCHAR(200)  | 否 | 否   | 否   | -                 | 视频标题（冗余快照）              |
| video_cover | VARCHAR(500)  | 否 | 否   | 是   | NULL              | 视频封面 URL（冗余快照）          |
| author_name | VARCHAR(64)   | 否 | 否   | 否   | -                 | 作者名（冗余快照）                |
| length      | VARCHAR(20)   | 否 | 否   | 是   | NULL              | 视频时长，格式如 "12:30"（冗余快照）|
| progress    | INT           | 否 | 否   | 否   | 0                 | 观看进度（秒）                    |
| status      | TINYINT       | 否 | 否   | 否   | 1                 | 视频状态：0=失效，1=有效          |
| is_deleted  | BIGINT        | 否 | 否   | 否   | 0                 | 软删除：0=否，>0=删除时间戳       |
| create_time | DATETIME      | 否 | 否   | 否   | CURRENT_TIMESTAMP | 首次观看时间                      |
| update_time | DATETIME      | 否 | 否   | 否   | CURRENT_TIMESTAMP | 最近观看时间（ON UPDATE 自动更新）|

**索引设计**

- 主键索引：`PRIMARY KEY (id)`
- 唯一索引：`uk_user_video_deleted (user_id, video_id, is_deleted)` —— 支持逻辑删除后重新添加
- 普通索引：`idx_user_deleted_update (user_id, is_deleted, update_time DESC)` —— 场景：分页查询用户未删除的历史列表

**DDL 语句**

```sql
CREATE TABLE `t_video_history` (
  `id` BIGINT NOT NULL COMMENT '主键ID (雪花算法)',
  `user_id` BIGINT NOT NULL COMMENT '用户ID',
  `video_id` BIGINT NOT NULL COMMENT '视频ID',
  `video_title` VARCHAR(200) NOT NULL COMMENT '视频标题（冗余快照）',
  `video_cover` VARCHAR(500) DEFAULT NULL COMMENT '视频封面URL（冗余快照）',
  `author_name` VARCHAR(64) NOT NULL COMMENT '作者名（冗余快照）',
  `length` VARCHAR(20) DEFAULT NULL COMMENT '视频时长（冗余快照）',
  `progress` INT NOT NULL DEFAULT 0 COMMENT '观看进度（秒）',
  `status` TINYINT NOT NULL DEFAULT 1 COMMENT '视频状态：0=失效，1=有效',
  `is_deleted` BIGINT NOT NULL DEFAULT 0 COMMENT '软删除：0=否，>0=删除时间戳',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '首次观看时间',
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最近观看时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_video_deleted` (`user_id`, `video_id`, `is_deleted`),
  KEY `idx_user_deleted_update` (`user_id`, `is_deleted`, `update_time` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户视频观看历史表';
```

**冗余字段说明**

| 字段        | 来源          | 说明                                      |
|------------|---------------|-------------------------------------------|
| video_title| 视频表        | 首次记录时写入，视频改名后历史记录不变     |
| video_cover| 视频表        | 首次记录时写入，作为历史快照保留           |
| author_name| 用户表        | 首次记录时写入，作者改名后历史记录不变     |
| length     | 视频表        | 首次记录时写入，视频时长一般不会变化       |

**状态字段说明**

| 字段   | 值  | 说明                                           |
|--------|-----|------------------------------------------------|
| status | 1   | 有效（默认），视频正常可播放                    |
| status | 0   | 失效，视频已被删除或下架，前端展示"视频已失效"  |

> 说明：
> - 冗余字段在首次写入历史记录时填充，后续更新进度时不修改冗余字段。这样即使原视频被删除或修改，历史记录仍能正常展示。
> - 当视频被删除时，可通过定时任务或消息队列批量更新相关历史记录的 `status` 为 0。

### 5.3 简单 ER 关系说明

- 一个用户（user）对应多条历史记录（video_history）—— 一对多
- 一个视频（video）可被多个用户观看，产生多条历史记录 —— 一对多
- 同一用户对同一视频的有效记录（`is_deleted=0`）仅保留一条，通过 `uk_user_video_deleted` 唯一索引保证
- 历史记录表冗余存储视频快照信息，与视频表解耦，支持视频删除后历史仍可展示

---

## 6. Redis Key 设计

### 6.1 Key 设计表格

| Key 名称     | 类型   | 格式                                          | TTL   | 用途                              |
|-------------|--------|----------------------------------------------|-------|-----------------------------------|
| 防刷限流     | String | `interaction:view:limit:{userId}:{videoId}`  | 6h    | 同一用户同一视频 6h 内仅计 1 次    |
| 历史列表     | ZSet   | `interaction:history:video:{userId}`         | 7d    | 用户最近 100 条观看历史缓存        |
| 播放量统计   | Hash   | `interaction:stats:view:biz_video:{videoId}` | 30d   | 视频统计数据（复用现有 Key 结构）  |

### 6.2 Key 详细说明

**防刷限流 Key**

- **格式**：`interaction:view:limit:{userId}:{videoId}`
- **类型**：String
- **Value**：`1`（仅标记存在即可）
- **TTL**：6 小时（21600 秒）
- **用途**：校验是否为有效播放。若 Key 存在，表示 6h 内已播放过，不再计入播放量。

**历史列表 Key**

- **格式**：`interaction:history:video:{userId}`
- **类型**：ZSet
- **Member**：`videoId`（视频 ID）
- **Score**：`timestamp`（毫秒时间戳，保证最新在前）
- **TTL**：7 天（604800 秒）
- **容量限制**：最多保留 100 条，使用 `ZREMRANGEBYRANK` 裁剪

### 6.3 RedisKeyUtils 扩展（代码示例）

在 `RedisKeyUtils.java` 中新增以下方法：

```java
// ============== 播放相关 Key ========================
// 防刷限流 Key
private static final String KEY_PREFIX_VIEW_LIMIT = INTERACTION_PREFIX + "view:limit:";
private static final long TTL_VIEW_LIMIT = 6 * 60 * 60L; // 6小时

// 历史记录 Key
private static final String KEY_PREFIX_HISTORY_VIDEO = INTERACTION_PREFIX + "history:video:";
private static final long TTL_HISTORY = 7 * 24 * 60 * 60L; // 7天
private static final int HISTORY_CACHE_LIMIT = 100; // 缓存界限：100条

/**
 * 获取播放防刷限流 Key
 * @param userId 用户ID
 * @param videoId 视频ID
 */
public static String getKeyViewLimit(Long userId, Long videoId) {
    return KEY_PREFIX_VIEW_LIMIT + userId + ":" + videoId;
}

/**
 * 获取播放防刷限流过期时间
 */
public static Long getExpireTimeViewLimit() {
    return TTL_VIEW_LIMIT + RandomUtil.randomLong(0, RANDOM_RANGE);
}

/**
 * 获取用户历史记录 Key
 * @param userId 用户ID
 */
public static String getKeyHistoryVideo(Long userId) {
    return KEY_PREFIX_HISTORY_VIDEO + userId;
}

/**
 * 获取历史记录过期时间
 */
public static Long getExpireTimeHistory() {
    return TTL_HISTORY + RandomUtil.randomLong(0, RANDOM_RANGE);
}

/**
 * 获取历史记录缓存上限
 */
public static int getHistoryCacheLimit() {
    return HISTORY_CACHE_LIMIT;
}
```

---

## 7. 接口设计

### 7.1 接口总览

| 模块       | 接口名称          | 方法   | 路径                                   | 是否核心(MVP) |
|-----------|-------------------|--------|----------------------------------------|---------------|
| 播放模块   | 上报播放          | POST   | /api/v1/play/view/report               | 是            |
| 播放模块   | 查询历史记录      | GET    | /api/v1/play/history                   | 是            |
| 播放模块   | 删除单条历史记录  | POST   | /api/v1/play/history/delete/{videoId}  | 是            |
| 播放模块   | 清空全部历史记录  | POST   | /api/v1/play/history/clear             | 是            |
| 播放模块   | 获取观看进度      | GET    | /api/v1/play/progress/{videoId}        | 是            |
| 播放模块   | 获取视频播放量    | GET    | /api/v1/play/view/count/{videoId}      | 是            |

---

### 7.2 接口：上报播放（核心）

- **方法 & 路径**
  - 方法：`POST`
  - 路径：`/api/v1/play/view/report`

- **接口简介**
  - 用户播放视频时调用，上报播放事件。系统进行防刷校验后计入播放量，并记录历史。

- **权限要求**
  - 是否需要登录：否（未登录用户也可上报，但不记录历史）
  - 角色要求：无

##### 请求参数

- **请求方式**：Body(JSON)

| 参数名    | 位置 | 类型   | 必填 | 可空 | 业务校验规则        | 示例值 |
|----------|------|--------|------|------|---------------------|--------|
| videoId  | body | Long   | 是   | 否   | >0，视频必须存在    | 10001  |
| progress | body | Integer| 否   | 是   | >=0，观看进度（秒） | 120    |

##### 请求示例

```http
POST /api/v1/play/view/report HTTP/1.1
Content-Type: application/json
Authorization: Bearer <token>

{
  "videoId": 10001,
  "progress": 120
}
```

##### 响应数据结构

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "counted": true
  }
}
```

- **data 字段说明**

| 字段名   | 类型    | 可空 | 说明                                 | 示例值 |
|---------|---------|------|--------------------------------------|--------|
| counted | Boolean | 否   | 是否计入有效播放（false 表示被防刷）  | true   |

##### 响应示例（成功-有效播放）

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "counted": true
  }
}
```

##### 响应示例（成功-重复播放）

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "counted": false
  }
}
```

##### 错误码设计

| 错误码    | HTTP 状态 | 文案示例             | 说明               |
|----------|-----------|----------------------|--------------------|
| 0        | 200       | OK                   | 成功               |
| 2001001  | 200       | 视频ID不能为空       | 参数校验失败       |
| 2001002  | 200       | 视频不存在           | 业务对象不存在     |
| 2001500  | 200       | 服务繁忙，请稍后重试 | 未预期异常         |

##### 业务规则说明

- 规则 R1：`videoId` 必须存在且有效。
- 规则 R2：同一用户（userId）+ 同一视频（videoId）在 6 小时内重复播放，仅计 1 次有效播放量。
- 规则 R3：未登录用户根据 IP + videoId 进行防刷校验（可使用 `X-Forwarded-For` 或客户端 IP）。
- 规则 R4：无论是否为有效播放，登录用户均更新历史记录的时间戳。

---

### 7.3 接口：查询历史记录（核心）

- **方法 & 路径**
  - 方法：`GET`
  - 路径：`/api/v1/play/history`

- **接口简介**
  - 登录用户查询自己的视频观看历史列表，按最近观看时间倒序排列。

- **权限要求**
  - 是否需要登录：是
  - 角色要求：`User`

##### 请求参数

- **请求方式**：Query

| 参数名    | 位置  | 类型    | 必填 | 可空 | 业务校验规则       | 示例值 |
|----------|-------|---------|------|------|--------------------|--------|
| pageNum  | query | Integer | 否   | 否   | >=1，默认 1        | 1      |
| pageSize | query | Integer | 否   | 否   | 1～100，默认 20    | 20     |

##### 请求示例

```http
GET /api/v1/play/history?pageNum=1&pageSize=20 HTTP/1.1
Authorization: Bearer <token>
```

##### 响应数据结构

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "list": [],
    "pageNum": 1,
    "pageSize": 20,
    "total": 0
  }
}
```

- **list 元素字段说明**

| 字段名      | 类型   | 可空 | 说明                          | 示例值                | 数据来源        |
|------------|--------|------|-------------------------------|-----------------------|----------------|
| videoId    | Long   | 否   | 视频 ID                       | 10001                 | t_video_history |
| videoTitle | String | 否   | 视频标题                      | "Java 入门教程"       | 冗余字段        |
| videoCover | String | 是   | 视频封面 URL                  | "https://..."         | 冗余字段        |
| length     | String | 是   | 视频时长                      | "12:30"               | 冗余字段        |
| authorName | String | 否   | 作者昵称                      | "张三"                | 冗余字段        |
| progress   | Integer| 否   | 观看进度（秒）                | 120                   | t_video_history |
| status     | Integer| 否   | 视频状态：0=失效，1=有效      | 1                     | t_video_history |
| updateTime | String | 否   | 最近观看时间                  | "2026-02-02 10:30:00" | t_video_history |

> 说明：由于历史记录表已冗余视频快照信息，响应字段直接从 `t_video_history` 表获取，无需关联查询视频表。`status=0` 表示视频已失效（被删除），前端可展示"视频已失效"提示。

##### 响应示例（成功）

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "list": [
      {
        "videoId": 10001,
        "videoTitle": "Java 入门教程",
        "videoCover": "https://cdn.example.com/cover/10001.jpg",
        "length": "12:30",
        "authorName": "张三",
        "progress": 120,
        "status": 1,
        "updateTime": "2026-02-02 10:30:00"
      }
    ],
    "pageNum": 1,
    "pageSize": 20,
    "total": 1
  }
}
```

##### 错误码设计

| 错误码    | HTTP 状态 | 文案示例             | 说明           |
|----------|-----------|----------------------|----------------|
| 0        | 200       | OK                   | 成功           |
| 2001401  | 401       | 未登录或登录已过期   | 鉴权失败       |
| 2001500  | 200       | 服务繁忙，请稍后重试 | 未预期异常     |

##### 业务规则说明

- 规则 R1：仅返回当前登录用户的历史记录（`is_deleted = 0`）。
- 规则 R2：结果按 `updateTime` 倒序排列（最近观看的在前）。
- 规则 R3：直接从 MySQL 分页查询，利用冗余字段返回视频快照信息。

---

### 7.4 接口：获取观看进度（核心）

- **方法 & 路径**
  - 方法：`GET`
  - 路径：`/api/v1/play/progress/{videoId}`

- **接口简介**
  - 用户进入视频详情页时，获取该视频的观看进度，用于实现续播功能。

- **权限要求**
  - 是否需要登录：是
  - 角色要求：`User`

##### 请求参数

- **请求方式**：Path

| 参数名   | 位置 | 类型 | 必填 | 可空 | 业务校验规则     | 示例值 |
|---------|------|------|------|------|------------------|--------|
| videoId | path | Long | 是   | 否   | >0，视频必须存在 | 10001  |

##### 请求示例

```http
GET /api/v1/play/progress/10001 HTTP/1.1
Authorization: Bearer <token>
```

##### 响应数据结构

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "videoId": 10001,
    "progress": 120,
    "hasHistory": true
  }
}
```

- **data 字段说明**

| 字段名      | 类型    | 可空 | 说明                              | 示例值 |
|------------|---------|------|-----------------------------------|--------|
| videoId    | Long    | 否   | 视频 ID                           | 10001  |
| progress   | Integer | 否   | 观看进度（秒），无记录时返回 0     | 120    |
| hasHistory | Boolean | 否   | 是否有历史记录                     | true   |

##### 响应示例（有历史记录）

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "videoId": 10001,
    "progress": 120,
    "hasHistory": true
  }
}
```

##### 响应示例（无历史记录）

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "videoId": 10001,
    "progress": 0,
    "hasHistory": false
  }
}
```

##### 错误码设计

| 错误码    | HTTP 状态 | 文案示例             | 说明           |
|----------|-----------|----------------------|----------------|
| 0        | 200       | OK                   | 成功           |
| 2001001  | 200       | 视频ID不能为空       | 参数校验失败   |
| 2001401  | 401       | 未登录或登录已过期   | 鉴权失败       |
| 2001500  | 200       | 服务繁忙，请稍后重试 | 未预期异常     |

##### 业务规则说明

- 规则 R1：仅返回当前登录用户对该视频的观看进度。
- 规则 R2：优先从 MySQL 查询（进度数据需要精确），Redis ZSet 仅存储 videoId 不存储进度。
- 规则 R3：若无历史记录，返回 `progress=0`，`hasHistory=false`。

---

### 7.5 接口：删除单条历史记录（核心）

- **方法 & 路径**
  - 方法：`POST`
  - 路径：`/api/v1/play/history/delete/{videoId}`

- **接口简介**
  - 用户删除某个视频的观看历史记录。

- **权限要求**
  - 是否需要登录：是
  - 角色要求：`User`

##### 请求参数

- **请求方式**：Path

| 参数名   | 位置 | 类型 | 必填 | 可空 | 业务校验规则 | 示例值 |
|---------|------|------|------|------|--------------|--------|
| videoId | path | Long | 是   | 否   | >0           | 10001  |

##### 请求示例

```http
POST /api/v1/play/history/delete/10001 HTTP/1.1
Authorization: Bearer <token>
```

##### 响应数据结构

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "deleted": true
  }
}
```

- **data 字段说明**

| 字段名   | 类型    | 可空 | 说明                             | 示例值 |
|---------|---------|------|----------------------------------|--------|
| deleted | Boolean | 否   | 是否删除成功（记录不存在也返回 true）| true   |

##### 响应示例

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "deleted": true
  }
}
```

##### 错误码设计

| 错误码    | HTTP 状态 | 文案示例             | 说明           |
|----------|-----------|----------------------|----------------|
| 0        | 200       | OK                   | 成功           |
| 2001001  | 200       | 视频ID不能为空       | 参数校验失败   |
| 2001401  | 401       | 未登录或登录已过期   | 鉴权失败       |
| 2001500  | 200       | 服务繁忙，请稍后重试 | 未预期异常     |

##### 业务规则说明

- 规则 R1：仅能删除当前登录用户自己的历史记录。
- 规则 R2：采用逻辑删除，设置 `is_deleted = 当前时间戳`。
- 规则 R3：同时删除 Redis ZSet 中的成员。
- 规则 R4：记录不存在或已删除时也返回成功（幂等性）。

---

### 7.6 接口：清空全部历史记录（核心）

- **方法 & 路径**
  - 方法：`POST`
  - 路径：`/api/v1/play/history/clear`

- **接口简介**
  - 用户清空自己的全部观看历史记录。

- **权限要求**
  - 是否需要登录：是
  - 角色要求：`User`

##### 请求参数

- **请求方式**：无参数

##### 请求示例

```http
POST /api/v1/play/history/clear HTTP/1.1
Authorization: Bearer <token>
```

##### 响应数据结构

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "deletedCount": 50
  }
}
```

- **data 字段说明**

| 字段名       | 类型    | 可空 | 说明               | 示例值 |
|-------------|---------|------|--------------------|--------|
| deletedCount| Integer | 否   | 删除的记录数量      | 50     |

##### 响应示例

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "deletedCount": 50
  }
}
```

##### 错误码设计

| 错误码    | HTTP 状态 | 文案示例             | 说明           |
|----------|-----------|----------------------|----------------|
| 0        | 200       | OK                   | 成功           |
| 2001401  | 401       | 未登录或登录已过期   | 鉴权失败       |
| 2001500  | 200       | 服务繁忙，请稍后重试 | 未预期异常     |

##### 业务规则说明

- 规则 R1：仅删除当前登录用户的全部历史记录。
- 规则 R2：采用逻辑删除，批量设置 `is_deleted = 当前时间戳`。
- 规则 R3：同时清空 Redis ZSet（直接删除 Key）。
- 规则 R4：无记录时返回 `deletedCount=0`。

---

### 7.7 接口：获取视频播放量（核心）

- **方法 & 路径**
  - 方法：`GET`
  - 路径：`/api/v1/play/view/count/{videoId}`

- **接口简介**
  - 获取指定视频的播放量，用于在视频详情页展示。

- **权限要求**
  - 是否需要登录：否
  - 角色要求：无

##### 请求参数

- **请求方式**：Path

| 参数名   | 位置 | 类型 | 必填 | 可空 | 业务校验规则     | 示例值 |
|---------|------|------|------|------|------------------|--------|
| videoId | path | Long | 是   | 否   | >0               | 10001  |

##### 请求示例

```http
GET /api/v1/play/view/count/10001 HTTP/1.1
```

##### 响应数据结构

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "videoId": 10001,
    "viewCount": 12345
  }
}
```

- **data 字段说明**

| 字段名    | 类型 | 可空 | 说明                     | 示例值 |
|----------|------|------|--------------------------|--------|
| videoId  | Long | 否   | 视频 ID                  | 10001  |
| viewCount| Long | 否   | 播放量（无记录时返回 0）  | 12345  |

##### 响应示例

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "videoId": 10001,
    "viewCount": 12345
  }
}
```

##### 错误码设计

| 错误码    | HTTP 状态 | 文案示例             | 说明           |
|----------|-----------|----------------------|----------------|
| 0        | 200       | OK                   | 成功           |
| 2001001  | 200       | 视频ID不能为空       | 参数校验失败   |
| 2001500  | 200       | 服务繁忙，请稍后重试 | 未预期异常     |

##### 业务规则说明

- 规则 R1：优先从 Redis Hash 读取（`interaction:stats:view:biz_video:{videoId}`）。
- 规则 R2：若 Redis 缓存未命中，回源 MySQL 查询并回填缓存。
- 规则 R3：视频不存在或无播放记录时返回 `viewCount=0`。

---

## 8. 接口实现流程设计

### 8.1 上报播放接口流程（POST /api/v1/play/view/report）

**文字步骤**

1. **参数校验**：
   - 校验 `videoId` > 0，否则返回错误码 `2001001`。
2. **获取用户信息**：
   - 从 `Authorization` 解析 `userId`（可选，未登录则为 null）。
   - 未登录用户获取客户端 IP 作为防刷标识。
3. **视频存在性校验**（可选，MVP 可跳过）：
   - 校验 `videoId` 对应的视频是否存在。
4. **防刷校验**：
   - 构建防刷 Key：`interaction:view:limit:{userId}:{videoId}`（未登录用 IP 替代 userId）。
   - 执行 `SETNX` 操作，设置 TTL 为 6 小时。
   - 若返回 false（Key 已存在），标记 `counted = false`，跳转步骤 7。
   - 若返回 true（Key 不存在），标记 `counted = true`，继续步骤 5。
5. **写入播放量缓冲**：
   - 调用 `StatLocalBuffer.increment(BIZ_VIDEO, OPERATION_PLAY, videoId, 1)`。
   - 数据由定时任务批量刷入 Redis 和数据库。
6. **设置防刷 Key**：
   - 上一步 SETNX 成功已设置，无需重复操作。
7. **更新历史记录（仅登录用户）**：
   - 若 `userId` 不为空：
     - 执行 `ZADD interaction:history:video:{userId} {timestamp} {videoId}`。
     - 执行 `ZREMRANGEBYRANK interaction:history:video:{userId} 0 -101` 裁剪超出 100 条的数据。
     - 刷新 ZSet 的 TTL 为 7 天。
8. **异步持久化历史（仅登录用户）**：
   - 提交异步任务，执行 Upsert 写入 `t_video_history` 表。
9. **返回结果**：
   - 返回 `{ "counted": true/false }`。

**Mermaid 流程图**

```mermaid
flowchart TD
    A[接收播放上报请求] --> B[参数校验 videoId]
    B -->|失败| B1[返回参数错误]
    B -->|通过| C{用户已登录?}
    C -->|否| D[获取客户端IP作为标识]
    C -->|是| E[获取userId]
    D --> F{Redis 防刷校验 SETNX}
    E --> F
    F -->|Key已存在 6h内重复| G[counted = false]
    F -->|Key不存在 有效播放| H[counted = true]
    H --> I[StatLocalBuffer.increment]
    I --> J[设置防刷Key TTL=6h]
    J --> K{用户已登录?}
    G --> K
    K -->|否| L[返回结果]
    K -->|是| M[ZADD 更新 ZSet 历史]
    M --> N[ZREMRANGEBYRANK 裁剪至100条]
    N --> O[刷新 ZSet TTL]
    O --> P[异步任务: Upsert MySQL]
    P --> L
```

### 8.2 查询历史记录接口流程（GET /api/v1/play/history）

**文字步骤**

1. **鉴权校验**：
   - 校验 `Authorization` 中的 token，解析出 `userId`。
   - 无效则返回错误码 `2001401`。
2. **参数处理**：
   - 处理 `pageNum`（默认 1）和 `pageSize`（默认 20）。
3. **查询 MySQL**：
   - 直接从 `t_video_history` 表分页查询，条件 `user_id = {userId} AND is_deleted = 0`。
   - 按 `update_time DESC` 排序。
   - 由于表中已冗余视频快照信息，无需再关联视频表。
4. **组装响应**：
   - 直接使用历史记录中的冗余字段（video_title, video_cover, author_name, length）。
   - 返回分页结果。

> 说明：由于历史记录表已冗余视频快照信息，查询时直接读取 MySQL 即可，无需再查询视频表或 Redis 缓存，简化了查询逻辑。Redis ZSet 主要用于上报播放时的快速去重和裁剪，查询历史直接走 MySQL 索引。

**Mermaid 流程图**

```mermaid
flowchart TD
    A[接收查询历史请求] --> B{鉴权校验}
    B -->|失败| B1[返回未登录错误]
    B -->|通过| C[解析分页参数]
    C --> D["MySQL 分页查询 t_video_history"]
    D --> E["条件: user_id AND is_deleted=0"]
    E --> F["排序: update_time DESC"]
    F --> G[直接使用冗余字段组装响应]
    G --> H[返回分页结果]
```

### 8.3 获取观看进度接口流程（GET /api/v1/play/progress/{videoId}）

**文字步骤**

1. **鉴权校验**：
   - 校验 `Authorization` 中的 token，解析出 `userId`。
   - 无效则返回错误码 `2001401`。
2. **参数校验**：
   - 校验 `videoId` > 0。
3. **查询历史记录**：
   - 从 MySQL 查询 `t_video_history` 表，条件：`user_id = {userId} AND video_id = {videoId}`。
4. **组装响应**：
   - 若记录存在，返回 `progress` 和 `hasHistory=true`。
   - 若记录不存在，返回 `progress=0` 和 `hasHistory=false`。

**Mermaid 流程图**

```mermaid
flowchart TD
    A[接收获取进度请求] --> B{鉴权校验}
    B -->|失败| B1[返回未登录错误]
    B -->|通过| C[参数校验 videoId]
    C -->|失败| C1[返回参数错误]
    C -->|通过| D[查询 MySQL t_video_history]
    D --> E{记录存在?}
    E -->|是| F["返回 progress, hasHistory=true"]
    E -->|否| G["返回 progress=0, hasHistory=false"]
```

### 8.4 删除单条历史记录接口流程（POST /api/v1/play/history/delete/{videoId}）

**文字步骤**

1. **鉴权校验**：
   - 校验 `Authorization` 中的 token，解析出 `userId`。
   - 无效则返回错误码 `2001401`。
2. **参数校验**：
   - 校验 `videoId` > 0。
3. **删除 Redis 缓存**：
   - 执行 `ZREM interaction:history:video:{userId} {videoId}`。
4. **删除 MySQL 记录**：
   - 执行 `DELETE FROM t_video_history WHERE user_id = {userId} AND video_id = {videoId}`。
5. **返回结果**：
   - 返回 `deleted=true`（幂等性，无论是否有记录都返回成功）。

**Mermaid 流程图**

```mermaid
flowchart TD
    A[接收删除历史请求] --> B{鉴权校验}
    B -->|失败| B1[返回未登录错误]
    B -->|通过| C[参数校验 videoId]
    C -->|失败| C1[返回参数错误]
    C -->|通过| D[ZREM 删除 Redis ZSet 成员]
    D --> E[DELETE 删除 MySQL 记录]
    E --> F["返回 deleted=true"]
```

### 8.5 清空全部历史记录接口流程（POST /api/v1/play/history/clear）

**文字步骤**

1. **鉴权校验**：
   - 校验 `Authorization` 中的 token，解析出 `userId`。
   - 无效则返回错误码 `2001401`。
2. **删除 Redis 缓存**：
   - 执行 `DEL interaction:history:video:{userId}`（直接删除整个 Key）。
3. **删除 MySQL 记录**：
   - 执行 `DELETE FROM t_video_history WHERE user_id = {userId}`。
   - 获取受影响的行数作为 `deletedCount`。
4. **返回结果**：
   - 返回 `deletedCount`。

**Mermaid 流程图**

```mermaid
flowchart TD
    A[接收清空历史请求] --> B{鉴权校验}
    B -->|失败| B1[返回未登录错误]
    B -->|通过| C[DEL 删除 Redis Key]
    C --> D[DELETE 删除 MySQL 全部记录]
    D --> E[获取删除行数 deletedCount]
    E --> F[返回 deletedCount]
```

### 8.6 获取视频播放量接口流程（GET /api/v1/play/view/count/{videoId}）

**文字步骤**

1. **参数校验**：
   - 校验 `videoId` > 0。
2. **读取 Redis 缓存**：
   - 执行 `HGET interaction:stats:view:biz_video:{videoId} play`。
3. **缓存命中判断**：
   - 若命中，直接返回 `viewCount`。
   - 若未命中，回源 MySQL 查询 `t_video_stats` 表。
4. **回填缓存**（可选）：
   - 若从 MySQL 查到数据，回填 Redis 缓存。
5. **返回结果**：
   - 返回 `videoId` 和 `viewCount`。

**Mermaid 流程图**

```mermaid
flowchart TD
    A[接收获取播放量请求] --> B[参数校验 videoId]
    B -->|失败| B1[返回参数错误]
    B -->|通过| C["HGET Redis stats:view:biz_video:{videoId}"]
    C --> D{缓存命中?}
    D -->|是| E[获取 viewCount]
    D -->|否| F[回源 MySQL 查询 t_video_stats]
    F --> G{记录存在?}
    G -->|是| H[回填 Redis 缓存]
    G -->|否| I[viewCount = 0]
    H --> E
    I --> E
    E --> J[返回 videoId 和 viewCount]
```

---

## 9. 关键实现说明

### 9.1 StatLocalBuffer 集成说明

`StatLocalBuffer` 是项目中已有的本地计数缓冲组件，核心机制：

1. **本地聚合**：使用 `ConcurrentHashMap` + `LongAdder` 在内存中聚合计数。
2. **定时刷盘**：每秒执行一次，将聚合后的增量通过 Lua 脚本批量写入 Redis。
3. **冷数据淘汰**：超过 24 小时无变化的 Key 自动从内存清除。

**播放计数调用示例**：

```java
@Resource
private StatLocalBuffer statLocalBuffer;

public void reportView(Long videoId) {
    // 写入本地缓冲，由定时任务异步刷入 Redis
    statLocalBuffer.increment(BizContentType.BIZ_VIDEO, InteractOperationType.OPERATION_PLAY, videoId, 1);
}
```

**数据流向**：

```
请求 → StatLocalBuffer(内存) → 定时任务(1s) → Redis Hash(增量+全量) → 定时任务(分钟级) → MySQL
```

### 9.2 Redis ZSet 历史记录维护

**写入与裁剪逻辑**：

```java
@Resource
private StringRedisTemplate stringRedisTemplate;

public void updateHistory(Long userId, Long videoId) {
    String key = RedisKeyUtils.getKeyHistoryVideo(userId);
    long timestamp = System.currentTimeMillis();
    
    // 1. ZADD：添加或更新记录（Score 为时间戳）
    stringRedisTemplate.opsForZSet().add(key, videoId.toString(), timestamp);
    
    // 2. ZREMRANGEBYRANK：裁剪，仅保留最新 100 条
    // 删除排名从 0 到 -(MAX_SIZE+1) 的元素，即删除最旧的超出部分
    int maxSize = RedisKeyUtils.getHistoryCacheLimit();
    stringRedisTemplate.opsForZSet().removeRange(key, 0, -maxSize - 1);
    
    // 3. 刷新 TTL
    stringRedisTemplate.expire(key, RedisKeyUtils.getExpireTimeHistory(), TimeUnit.SECONDS);
}
```

**裁剪原理**：

- ZSet 按 Score 升序存储，Score 为时间戳，因此最旧的记录在头部（rank=0）。
- `ZREMRANGEBYRANK key 0 -101` 表示删除从 rank=0 到 rank=-(100+1) 的元素。
- 当 ZSet 长度 <= 100 时，该命令不会删除任何元素。
- 当 ZSet 长度 > 100 时，会删除最旧的记录，保留最新 100 条。

### 9.3 MySQL Upsert 策略

**SQL 语句**：

```sql
INSERT INTO t_video_history (
    id, user_id, video_id, video_title, video_cover, author_name, length, 
    progress, status, is_deleted, create_time, update_time
)
VALUES (
    #{id}, #{userId}, #{videoId}, #{videoTitle}, #{videoCover}, #{authorName}, #{length},
    #{progress}, 1, 0, NOW(), NOW()
)
ON DUPLICATE KEY UPDATE 
    progress = VALUES(progress),
    update_time = NOW();
```

**MyBatis-Plus 实现**：

```java
@Mapper
public interface VideoHistoryMapper extends BaseMapper<VideoHistory> {
    
    @Insert("INSERT INTO t_video_history " +
            "(id, user_id, video_id, video_title, video_cover, author_name, length, progress, status, is_deleted, create_time, update_time) " +
            "VALUES (#{id}, #{userId}, #{videoId}, #{videoTitle}, #{videoCover}, #{authorName}, #{length}, #{progress}, 1, 0, NOW(), NOW()) " +
            "ON DUPLICATE KEY UPDATE progress = VALUES(progress), update_time = NOW()")
    int upsert(VideoHistory history);
}
```

> 说明：Upsert 时仅更新 `progress` 和 `update_time`，冗余字段（video_title 等）保持首次写入的值不变。

### 9.4 异步写入配置

**线程池配置**：

```java
@Configuration
@EnableAsync
public class AsyncConfig {
    
    @Bean("historyAsyncExecutor")
    public Executor historyAsyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(1000);
        executor.setThreadNamePrefix("history-async-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }
}
```

**异步方法**：

```java
@Service
public class VideoHistoryService {
    
    @Resource
    private VideoHistoryMapper videoHistoryMapper;
    
    @Resource
    private VideoInfoClient videoInfoClient; // 视频信息远程调用客户端
    
    @Async("historyAsyncExecutor")
    public void saveHistoryAsync(Long userId, Long videoId, Integer progress) {
        // 1. 查询视频快照信息（用于冗余存储）
        VideoInfoDTO videoInfo = videoInfoClient.getVideoInfo(videoId);
        if (videoInfo == null) {
            log.warn("视频不存在，跳过历史记录写入, videoId: {}", videoId);
            return;
        }
        
        // 2. 构建历史记录实体
        VideoHistory history = new VideoHistory();
        history.setId(IdUtil.getSnowflakeNextId());
        history.setUserId(userId);
        history.setVideoId(videoId);
        // 冗余字段（首次写入时填充）
        history.setVideoTitle(videoInfo.getTitle());
        history.setVideoCover(videoInfo.getCover());
        history.setAuthorName(videoInfo.getAuthorName());
        history.setLength(videoInfo.getLength());
        // 进度
        history.setProgress(progress != null ? progress : 0);
        
        // 3. Upsert 写入（存在则仅更新 progress 和 update_time）
        videoHistoryMapper.upsert(history);
    }
}
```

### 9.5 删除历史记录实现（逻辑删除）

**删除单条记录**：

```java
public void deleteHistory(Long userId, Long videoId) {
    String key = RedisKeyUtils.getKeyHistoryVideo(userId);
    
    // 1. 删除 Redis ZSet 成员
    stringRedisTemplate.opsForZSet().remove(key, videoId.toString());
    
    // 2. 逻辑删除 MySQL 记录（设置 is_deleted 为当前时间戳）
    long deleteTimestamp = System.currentTimeMillis();
    LambdaUpdateWrapper<VideoHistory> wrapper = new LambdaUpdateWrapper<>();
    wrapper.eq(VideoHistory::getUserId, userId)
           .eq(VideoHistory::getVideoId, videoId)
           .eq(VideoHistory::getIsDeleted, 0)  // 仅删除未删除的记录
           .set(VideoHistory::getIsDeleted, deleteTimestamp);
    videoHistoryMapper.update(null, wrapper);
}
```

**清空全部记录**：

```java
public int clearAllHistory(Long userId) {
    String key = RedisKeyUtils.getKeyHistoryVideo(userId);
    
    // 1. 删除 Redis Key
    stringRedisTemplate.delete(key);
    
    // 2. 逻辑删除 MySQL 全部记录
    long deleteTimestamp = System.currentTimeMillis();
    LambdaUpdateWrapper<VideoHistory> wrapper = new LambdaUpdateWrapper<>();
    wrapper.eq(VideoHistory::getUserId, userId)
           .eq(VideoHistory::getIsDeleted, 0)  // 仅删除未删除的记录
           .set(VideoHistory::getIsDeleted, deleteTimestamp);
    return videoHistoryMapper.update(null, wrapper);
}
```

> 说明：使用时间戳作为 `is_deleted` 的值，既标记了删除状态，又记录了删除时间。配合唯一索引 `uk_user_video_deleted`，支持用户删除后重新观看同一视频时创建新记录。

### 9.6 播放量查询实现

**从 Redis 读取播放量**：

```java
public Long getViewCount(Long videoId) {
    // 构建 Redis Key：interaction:stats:view:biz_video:{videoId}
    String key = RedisKeyUtils.getKeyStatsView(BizContentType.BIZ_VIDEO, videoId);
    String field = RedisKeyUtils.getFieldStats(InteractOperationType.OPERATION_PLAY);
    
    // 读取 Redis Hash
    Object value = stringRedisTemplate.opsForHash().get(key, field);
    if (value != null) {
        return Long.parseLong(value.toString());
    }
    
    // 缓存未命中，回源 MySQL（此处假设有 VideoStats 表）
    VideoStats stats = videoStatsMapper.selectById(videoId);
    if (stats != null) {
        // 可选：回填缓存
        return stats.getPlayCount();
    }
    
    return 0L;
}
```

**数据读取优先级**：

```
请求 → Redis Hash (stats:view) → MySQL (t_video_stats) → 返回 0
```

> 说明：播放量数据由 `StatLocalBuffer` 定时刷入 Redis，再由 `FlushStatsToDbJob` 定时同步到 MySQL。查询时优先读 Redis，保证实时性。

### 9.7 观看进度记录与读取

**上报播放时更新进度**：

- 上报接口携带 `progress` 参数（可选）。
- 进度数据存储在 `t_video_history.progress` 字段。
- 每次上报时，若 `progress > 0`，则更新该字段。

**读取进度**：

```java
public VideoProgressVO getProgress(Long userId, Long videoId) {
    LambdaQueryWrapper<VideoHistory> wrapper = new LambdaQueryWrapper<>();
    wrapper.eq(VideoHistory::getUserId, userId)
           .eq(VideoHistory::getVideoId, videoId)
           .eq(VideoHistory::getIsDeleted, 0);  // 仅查询未删除的记录
    VideoHistory history = videoHistoryMapper.selectOne(wrapper);
    
    VideoProgressVO vo = new VideoProgressVO();
    vo.setVideoId(videoId);
    if (history != null) {
        vo.setProgress(history.getProgress());
        vo.setHasHistory(true);
    } else {
        vo.setProgress(0);
        vo.setHasHistory(false);
    }
    return vo;
}
```

**续播逻辑（前端）**：

1. 进入视频详情页时，调用 `GET /api/v1/play/progress/{videoId}`。
2. 若 `hasHistory=true` 且 `progress > 0`，提示用户"是否从上次位置继续播放"。
3. 用户确认后，前端播放器跳转到 `progress` 秒位置。

---

## 10. MVP 范围内的非功能性要求（极简版）

**10.1 性能基线（仅 MVP）**

- 预估调用量：上报接口 QPS <= 500，历史查询 QPS <= 100。
- 目标延迟：P95 响应时间 < 50ms（上报接口）、< 100ms（查询接口）。

**10.2 安全要求**

- 查询历史接口必须鉴权，仅返回当前用户数据。
- 不在日志中输出完整 token。

**10.3 日志与监控**

- 上报接口打印 INFO 日志：`userId`、`videoId`、`counted`。
- 异步写入失败时打印 ERROR 日志。
- 监控指标：上报接口 QPS、防刷命中率、异步队列堆积数。

---

## 11. 后续优化与迭代点

**11.1 性能优化**

- 引入本地缓存：对热门视频的详情信息使用 Caffeine 本地缓存。
- 批量异步写入：将单条 Upsert 改为批量写入，降低 DB 压力。

**11.2 架构演进**

- 消息队列：历史记录写入改用 RocketMQ 异步消费，提高可靠性。
- 读写分离：历史查询走只读库。

**11.3 体验优化**

- 断点续传：上报进度支持更细粒度的进度上报（如每 10 秒上报一次）。
- 历史搜索：支持在历史记录中搜索视频。

**11.4 可观察性提升**

- 链路追踪：接入 Zipkin，追踪完整调用链。
- 告警：防刷命中率异常升高时触发告警。

---

## 12. 验收用例 / 最小测试清单

**12.1 正常流用例**

| 用例 ID | 场景描述                           | 前置条件                      | 期望结果                                |
|--------|------------------------------------|-------------------------------|-----------------------------------------|
| AT-01  | 登录用户首次播放视频               | 用户已登录；视频存在           | counted=true，历史列表可见该视频        |
| AT-02  | 登录用户 6h 内重复播放同一视频     | 6h 内已播放过该视频            | counted=false，历史记录时间戳更新       |
| AT-03  | 登录用户查询历史记录               | 用户有多条历史记录             | 按时间倒序返回，分页正确                |
| AT-04  | 未登录用户播放视频                 | 用户未登录                     | counted=true/false，无历史记录产生      |
| AT-05  | 上报播放携带观看进度               | 用户已登录；progress=120      | 历史记录中 progress 字段更新为 120      |
| AT-06  | 获取视频观看进度                   | 用户已观看过该视频             | 返回 hasHistory=true，progress > 0     |
| AT-07  | 删除单条历史记录                   | 用户有该视频的历史记录         | Redis 和 MySQL 中该记录均被删除         |
| AT-08  | 清空全部历史记录                   | 用户有多条历史记录             | 返回 deletedCount > 0，历史列表为空     |
| AT-09  | 获取视频播放量                     | 视频有播放记录                 | 返回 viewCount > 0                     |
| AT-10  | 未登录用户获取视频播放量           | 视频有播放记录                 | 返回 viewCount > 0（无需登录）          |

**12.2 异常/边界用例**

| 用例 ID | 场景描述                           | 输入/操作                     | 期望结果                                |
|--------|------------------------------------|-------------------------------|-----------------------------------------|
| AT-11  | videoId 为空                       | videoId 不传或为 null         | 返回 code=2001001                       |
| AT-12  | 未登录用户查询历史                 | 不带 token 调用查询接口        | 返回 code=2001401                       |
| AT-13  | 历史记录超过 100 条                | 连续播放 105 个不同视频        | ZSet 中仅保留最新 100 条                |
| AT-14  | Redis 宕机时上报播放               | 模拟 Redis 不可用              | 降级处理，不阻塞主流程，打印 ERROR 日志 |
| AT-15  | 获取不存在视频的播放量             | videoId 对应视频不存在         | 返回 viewCount=0                        |
| AT-16  | 获取未观看视频的进度               | 用户未观看过该视频             | 返回 hasHistory=false，progress=0      |
| AT-17  | 删除不存在的历史记录               | 用户未观看过该视频             | 返回 deleted=true（幂等性）             |
| AT-18  | 无历史记录时清空                   | 用户无任何历史记录             | 返回 deletedCount=0                     |
| AT-19  | 未登录用户删除历史                 | 不带 token 调用删除接口        | 返回 code=2001401                       |
| AT-20  | 未登录用户获取进度                 | 不带 token 调用进度接口        | 返回 code=2001401                       |

---

## 13. 附录：常量定义扩展

在 `InteractConstant.java` 中新增：

```java
// 播放历史相关
public static final int HISTORY_CACHE_LIMIT = 100; // 历史记录缓存上限
public static final long TTL_VIEW_LIMIT = 6 * 60 * 60L; // 防刷 Key TTL：6小时
public static final long TTL_HISTORY = 7 * 24 * 60 * 60L; // 历史 Key TTL：7天
```

---

> **使用说明**：
> - 本文档定义了视频播放计数与历史记录功能的 MVP 范围。
> - MVP 包含：播放上报（含防刷）、历史记录 CRUD、观看进度记录与续播、播放量实时查询。
> - 开发时请严格按照接口规范和流程图实现。
> - 可选功能（如未登录用户历史、批量播放量查询、播放量排行榜）留待后续版本迭代。


local key_latest = KEYS[1]
local member = ARGV[1]
local score_latest = tonumber(ARGV[2])
local ttl_physic = tonumber(ARGV[3])

local ret_latest = 0
-- ===========================
-- 时间榜维护 (Latest)
-- ===========================
-- 只有当列表 Key 存在时才操作 (防止冷启动或缓存击穿时写入空列表)
local key_type = redis.call('type', key_latest)['ok']
if key_type == 'zset' then
    redis.call('zadd', key_latest, score_latest, member)
    -- 始终保留最新的 200 条，删除索引 0 到 -201
    redis.call('zremrangebyrank', key_latest, 0, -201)
    redis.call('expire', key_latest, ttl_physic)
    ret_latest = 1
elseif key_type == 'string' then
    -- string 占位符（空评论区），删除后触发读时重建
    redis.call('del', key_latest)
    ret_latest = 2
end

-- 返回操作结果 [时间榜结果, 热门榜结果]
return ret_latest
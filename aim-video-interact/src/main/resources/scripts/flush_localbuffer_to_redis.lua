-- key
local viewKey = KEYS[1]
local incKey = KEYS[2]
local dirtyKey = KEYS[3]

-- args
local hashKey = ARGV[1]
local delta = tonumber(ARGV[2])
local ttl = tonumber(ARGV[3])
local dirtyMembers = ARGV[4]

-- 1. 必做：更新增量 & 记录脏数据
redis.call("hincrby", incKey, hashKey, delta)
redis.call("sadd", dirtyKey, dirtyMembers)

-- 2. 选做：尝试更新 View 层的 JSON
-- 优化：不需要先调 exists，直接 hget。如果 Key 不存在或 Field 不存在，都会返回 false
local jsonStr = redis.call("hget", viewKey, hashKey)

if not jsonStr then
    -- 前端展示缓存不存在，直接返回，等待下次查询触发重建
    return 0
end

-- 3. 安全解析与更新
local status, data = pcall(cjson.decode, jsonStr)
if not status then
    -- 数据损坏，记录错误或选择删除该脏字段
    return redis.error_reply("JSON Parsing Error: " .. tostring(data))
end

-- 更新数值
local oldVal = tonumber(data['data']) or 0
data['data'] = oldVal + delta

-- 【可选】如果你希望点赞也能顺延"逻辑过期时间"，可以在这里更新 data['expire']
-- data['expire'] = os.time() + 3600 -- 例如顺延1小时

local newJsonStr = cjson.encode(data)

-- 写回并保活
redis.call("hset", viewKey, hashKey, newJsonStr)
redis.call("expire", viewKey, ttl) -- 物理续期

return 1

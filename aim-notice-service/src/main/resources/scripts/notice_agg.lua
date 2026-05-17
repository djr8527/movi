-- KEYS[1]: notice:agg:key
-- ARGV[1]: senderId
-- ARGV[2]: limit
-- ARGV[3]: now
-- ARGV[4]: targetType

local key = KEYS[1]
local senderId = ARGV[1]
local limit = tonumber(ARGV[2])
local now = ARGV[3]
local targetType = ARGV[4]

-- 1. 获取已有的数据
local ids = redis.call('hget', key, 'senderIds')
local is_exist = false

-- 2. 检查 ID 是否已存在 (去重逻辑)
if ids and ids ~= "" then
    -- 在前后加逗号，搜索 ",101," 这种格式，防止 101 匹配到 1101
    if string.find("," .. ids .. ",", "," .. senderId .. ",") then
        is_exist = true
    end
end

-- 3. 如果 ID 不存在，才增加计数和追加列表
local count
if not is_exist then
    -- 只有不存在时才增加总计数
    count = redis.call('hincrby', key, 'count', 1)

    if not ids or ids == "" then
        -- 第一次初始化
        redis.call('hset', key, 'senderIds', senderId)
        redis.call('hset', key, 'firstTime', now)
        redis.call('hset', key, 'targetType', targetType)
    else
        -- 计算当前已存 ID 数量
        local _, comma_count = string.gsub(ids, ",", ",")
        local current_id_num = comma_count + 1

        if current_id_num < limit then
            -- 没达到上限，且不存在，追加
            redis.call('hset', key, 'senderIds', ids .. "," .. senderId)
        end
    end
else
    -- 如果 ID 已存在，不增计数，直接返回当前 count
    count = tonumber(redis.call('hget', key, 'count') or 0)
end

-- 记录最后更新时间
redis.call('hset', key, 'updateTime', now)

-- 兜底过期 10 分钟，防止定时任务异常导致 key 永驻
redis.call('expire', key, 600)

return count



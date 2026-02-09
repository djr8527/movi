-- keys
local keyZSet = KEYS[1]      -- history:zset:{userId}
local keyHash = KEYS[2]      -- history:progress:{userId}

-- args
local member = ARGV[1]       -- videoId
local score = ARGV[2]        -- viewTime (当前时间戳)
local progress = ARGV[3]     -- progress (秒)
local limitSize = tonumber(ARGV[4]) -- 保留条数 (e.g., 20)
local ttl = ARGV[5]          -- 过期时间 (秒)

-- 核心逻辑：以 ZSet 是否存在作为"热用户"的判断标准
if redis.call('EXISTS', keyZSet) == 1 then
    -- 1. 更新 ZSet (排序)
    redis.call('ZADD', keyZSet, score, member)

    -- 2. 裁剪 ZSet (只保留最新的 limitSize 条)
    -- 逻辑：删除从 0 到 倒数第(limitSize + 1)个
    -- 例如保留 20 条，就是删除 0 到 -21
    local removeEndIndex = -(limitSize + 1)
    redis.call('ZREMRANGEBYRANK', keyZSet, 0, removeEndIndex)

    -- 3. 续期 ZSet
    redis.call('EXPIRE', keyZSet, ttl)

    -- 4. 更新 Hash (进度)
    -- 只要 ZSet 在，Hash 就必须在，强制同步写入
    redis.call('HSET', keyHash, member, progress)
    redis.call('EXPIRE', keyHash, ttl)

    return 1 -- 成功更新缓存
else
    return 0 -- 缓存不存在，跳过
end
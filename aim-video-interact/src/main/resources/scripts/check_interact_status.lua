local key = KEYS[1]
local field = ARGV[1]
local action = tonumber(ARGV[2]) -- 1 点赞 0 取消点赞
local value = ARGV[3] -- 1 点赞 取消点赞删除
local ttl = tonumber(ARGV[4])

--1.检查是否已经点赞，未点赞则进行点赞
if redis.call('exists',key)==1 then -- key存在，进行后续操作，可以不存在就不管
    if action == 1 then
        if redis.call('hexists', key, field) == 1 then
            -- 已点赞，返回-1
            return -1
        else
            -- 未点赞，标记用户已点赞,返回1表示点赞成功
            redis.call('hset', key, field, value)
            redis.call('expire', key, ttl)
            return 1
        end
    end

    -- 2.检查是否已经点赞，已点赞则取消点赞
    if action == 0 then
        if redis.call('hexists', key, field) == 1 then
            redis.call('hdel', key, field)
            redis.call('expire', key, ttl)
            return 1
        else
            return -1
        end
    end
    -- 其他情况返回 -1
    return -1
else --key不存在
    if action == 1 then
        -- 点赞：写入状态标记，防止重复点赞
        redis.call('hset', key, field, value)
        redis.call('expire', key, ttl)
        return 1
    else
        -- 取消点赞：key都不存在，说明没点赞过
        return -1
    end
end




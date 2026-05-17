local key = KEYS[1]
local score = ARGV[1]
local member = ARGV[2]
local ttl = ARGV[3]
local limit = tonumber(ARGV[4])
if redis.call('exists', key) == 1 then
    local ret = redis.call('zadd', key, score, member)
    if limit and limit>0 then
        local count = redis.call('zcard',key)
        if count>limit then
           redis.call('zremrangebyrank',key,0,count-limit-1)
        end
    end
    if ttl then
        redis.call('expire', key, ttl)
    end
    return ret
else
    return -1
end
local key = KEYS[1]
local score = ARGV[1]
local member = ARGV[2]
local ttl = ARGV[3]
if redis.call('exists', key) == 1 then
    local ret = redis.call('zadd', key, score, member)
    if ttl then
        redis.call('expire', key, ttl)
    end
    return ret
else
    return -1
end
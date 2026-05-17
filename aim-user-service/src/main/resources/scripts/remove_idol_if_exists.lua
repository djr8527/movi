local key = KEYS[1]
local member = ARGV[1]
local ttl = ARGV[2]
if redis.call("exists", key) == 1 then
    local ret = redis.call('zrem', key, member)
    if ttl then
        redis.call('expire', key, ttl)
    end
    return ret
else
    return -1
end
local key = KEYS[1]
local ttl = ARGV[1]
if redis.call('exists',key) == 1 then
    local ret =  redis.call('incr',key)
    if ttl then redis.call('expire',key,ttl) end
    return ret
else
    return -1
end
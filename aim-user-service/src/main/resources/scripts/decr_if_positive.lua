local key = KEYS[1]
local ttl = ARGV[1]
local current = redis.call("get",key)
if current and tonumber(current)>0 then
    local ret = redis.call("decr",key)
    if ttl then redis.call('expire',key,ttl) end
    return ret
else
    return -1
end
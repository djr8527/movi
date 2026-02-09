local key = KEYS[1]
for i=1,#ARGV,2 do
    local field = ARGV[i];
    local delta = tonumber(ARGV[i+1])
    redis.call("hincrby",key,field,-delta)
end
return 1
local key = KEYS[1]
for i=1,#ARGV,2 do
    local field = ARGV[i];
    local delta = tonumber(ARGV[i+1])
    if delta and delta ~= 0 then
        redis.call("hincrby",key,field,-math.floor(delta))
    end
end
return 1
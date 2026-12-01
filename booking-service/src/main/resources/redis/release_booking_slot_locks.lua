-- 仅当锁持有令牌匹配时安全释放多个时间片前置锁
local token = ARGV[1]
local released = 0

for _, key in ipairs(KEYS) do
    if redis.call('GET', key) == token then
        redis.call('DEL', key)
        released = released + 1
    end
end

return released

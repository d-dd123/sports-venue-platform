-- 原子检查并批量抢占多个时间片前置锁（任一时间片已锁定则整体返回 0）
for _, key in ipairs(KEYS) do
    if redis.call('EXISTS', key) == 1 then
        return 0
    end
end

local token = ARGV[1]
local ttlSeconds = tonumber(ARGV[2])
for _, key in ipairs(KEYS) do
    redis.call('SET', key, token, 'EX', ttlSeconds)
end

return 1

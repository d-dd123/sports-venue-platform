-- 单 Key 原子令牌桶限流脚本（由应用侧传入 nowMs，兼容 Redis 3.0 / 7.x 与 Redis Cluster）
-- KEYS[1]: gw:rl:{group}:{subject}
-- ARGV[1]: replenishRatePerSec（每秒补充令牌数）
-- ARGV[2]: burstCapacity（桶容量上限）
-- ARGV[3]: nowMs（当前 UTC 毫秒时间戳）
-- ARGV[4]: requested（本次消耗令牌数，默认 1）
-- 返回值：{ allowed(1=放行/0=限流), remaining(剩余整数令牌), retryAfterMs }

local key = KEYS[1]
local rate = tonumber(ARGV[1])
local capacity = tonumber(ARGV[2])
local nowMs = tonumber(ARGV[3])
local requested = tonumber(ARGV[4])

if not rate or rate <= 0 or not capacity or capacity <= 0 or not nowMs or not requested or requested <= 0 then
    return {1, 0, 0}
end

local data = redis.call('HMGET', key, 'tokens', 'ts')
local tokens = tonumber(data[1])
local lastTs = tonumber(data[2])

if not tokens or not lastTs then
    tokens = capacity
    lastTs = nowMs
else
    local deltaMs = math.max(0, nowMs - lastTs)
    local filled = (deltaMs / 1000.0) * rate
    tokens = math.min(capacity, tokens + filled)
    lastTs = nowMs
end

local allowed = 0
local retryAfterMs = 0
if tokens >= requested then
    tokens = tokens - requested
    allowed = 1
else
    local missing = requested - tokens
    retryAfterMs = math.ceil((missing / rate) * 1000.0)
end

local ttlSeconds = math.max(60, math.ceil((capacity / rate) * 2))
redis.call('HMSET', key, 'tokens', string.format('%.6f', tokens), 'ts', tostring(lastTs))
redis.call('EXPIRE', key, ttlSeconds)

return {allowed, math.floor(tokens), retryAfterMs}

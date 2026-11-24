-- 原子轮换当前会话的 Refresh Token（在同一 sid 维度与退出脚本互斥）：
-- KEYS[1]: auth:session:{sid}
-- KEYS[2]: auth:refresh:{oldRefreshHash}
-- KEYS[3]: auth:refresh:{newRefreshHash}
-- ARGV[1]: sessionId
-- ARGV[2]: oldRefreshHash
-- ARGV[3]: newSessionJson（保持相同 sid、更新后的 refreshTokenHash 与原绝对过期时间戳）
-- ARGV[4]: nowEpochMs（当前 UTC 毫秒时间戳）

local sessionKey = KEYS[1]
local oldRefreshKey = KEYS[2]
local newRefreshKey = KEYS[3]

local sessionId = ARGV[1]
local oldRefreshHash = ARGV[2]
local newSessionJson = ARGV[3]
local nowEpochMs = tonumber(ARGV[4])

-- 1. 校验 Session 必须存在（若已被并发 Logout 删除，绝不重建 Session 或写入新 Refresh 映射）
local sessionJson = redis.call('GET', sessionKey)
if not sessionJson then
    return 0
end

local ok, session = pcall(cjson.decode, sessionJson)
if not ok or type(session) ~= 'table' then
    return 0
end

-- 2. CAS 校验当前 Refresh Token Hash 及反向映射均仍属于本次请求（防止并发重复消费旧 Refresh Token）
if session['refreshTokenHash'] ~= oldRefreshHash then
    return 0
end

local mappedSessionId = redis.call('GET', oldRefreshKey)
if mappedSessionId ~= sessionId then
    return 0
end

-- 3. 按绝对截止时间计算剩余 TTL（刷新不延长 Session 总有效期）
local expiresAtMs = tonumber(session['expiresAtEpochMs'])
if not expiresAtMs or not nowEpochMs then
    return 0
end

local remainingTtlMs = expiresAtMs - nowEpochMs
if remainingTtlMs <= 0 then
    redis.call('DEL', oldRefreshKey)
    redis.call('DEL', sessionKey)
    return 0
end

-- 4. 原子删除旧 Refresh 映射、更新 Session 中的新 Hash、写入新 Refresh 映射
redis.call('DEL', oldRefreshKey)
redis.call('SET', sessionKey, newSessionJson, 'PX', remainingTtlMs)
redis.call('SET', newRefreshKey, sessionId, 'PX', remainingTtlMs)

return remainingTtlMs

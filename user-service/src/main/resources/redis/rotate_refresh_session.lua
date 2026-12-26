-- 单 Key 原子轮换当前会话的 Refresh Token（在同一 sid 维度与退出脚本严格互斥，完全兼容 Redis Cluster）：
-- KEYS[1]: auth:session:{sid}
-- ARGV[1]: sessionId
-- ARGV[2]: oldRefreshHash
-- ARGV[3]: newSessionJson（保持相同 sid、更新后的 refreshTokenHash 与原绝对过期时间戳）
-- ARGV[4]: nowEpochMs（当前 UTC 毫秒时间戳）
-- 返回值：轮换成功返回剩余 TTL 毫秒数（> 0）；会话不存在、已被并发轮换/退出或已过期返回 0

local sessionKey = KEYS[1]

local sessionId = ARGV[1]
local oldRefreshHash = ARGV[2]
local newSessionJson = ARGV[3]
local nowEpochMs = tonumber(ARGV[4])

-- 1. 校验 Session 必须存在（若已被并发 Logout 删除，绝不重建 Session）
local sessionJson = redis.call('GET', sessionKey)
if not sessionJson then
    return 0
end

local ok, session = pcall(cjson.decode, sessionJson)
if not ok or type(session) ~= 'table' then
    return 0
end

-- 2. CAS 校验 sid 与当前 Refresh Token Hash 均仍匹配本次请求（防止并发重复消费旧 Refresh Token）
if session['sessionId'] ~= sessionId or session['refreshTokenHash'] ~= oldRefreshHash then
    return 0
end

-- 3. 按绝对截止时间计算剩余 TTL（刷新不延长 Session 总有效期）
local expiresAtMs = tonumber(session['expiresAtEpochMs'])
if not expiresAtMs or not nowEpochMs then
    return 0
end

local remainingTtlMs = expiresAtMs - nowEpochMs
if remainingTtlMs <= 0 then
    redis.call('DEL', sessionKey)
    return 0
end

-- 4. 原子更新权威会话中的新 refreshTokenHash，保持原绝对截止时间不变
redis.call('SET', sessionKey, newSessionJson, 'PX', remainingTtlMs)

return remainingTtlMs

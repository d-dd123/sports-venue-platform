-- 单 Key 原子撤销当前登录会话（兼容 Redis Cluster，不在脚本内跨槽动态拼 Key）：
-- KEYS[1]: auth:session:{sid}
-- 返回值：若会话存在且包含 refreshTokenHash 则返回该 Hash（供应用侧随后清理 auth:refresh:{hash}），否则返回空串

local sessionKey = KEYS[1]

local sessionJson = redis.call('GET', sessionKey)
if not sessionJson then
    -- 会话已不存在时幂等返回空串
    return ''
end

local refreshHash = ''
local ok, session = pcall(cjson.decode, sessionJson)
if ok and type(session) == 'table' then
    local candidate = session['refreshTokenHash']
    if type(candidate) == 'string' and #candidate > 0 then
        refreshHash = candidate
    end
end

redis.call('DEL', sessionKey)
return refreshHash

-- 原子删除当前登录会话及其刷新凭据映射（不再维护用户会话索引或撤销标记）：
-- KEYS[1]: auth:session:{sid}
-- ARGV[1]: auth:refresh:（刷新凭据索引键前缀）

local sessionKey = KEYS[1]
local refreshKeyPrefix = ARGV[1]

local sessionJson = redis.call('GET', sessionKey)
if not sessionJson then
    -- 会话已不存在时幂等返回成功
    return 1
end

local ok, session = pcall(cjson.decode, sessionJson)
if ok and type(session) == 'table' then
    local refreshHash = session['refreshTokenHash']
    if type(refreshHash) == 'string' and #refreshHash > 0 then
        redis.call('DEL', refreshKeyPrefix .. refreshHash)
    end
end

redis.call('DEL', sessionKey)
return 1

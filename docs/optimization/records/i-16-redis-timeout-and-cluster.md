# I-16 改造记录：默认 Redis 超时配置补齐与多 Key Lua/操作 Redis Cluster 兼容

> **关联条目**：[known-issues.md](../known-issues.md) `I-16`、[roadmap.md](../roadmap.md) `I-16`  
> **完成时间**：2026-12-26  
> **涉及模块**：`gateway-service`、`user-service`、`booking-service`（零表结构变更、零 API 契约变更）

---

## 1. 改造前问题

1. **基础配置缺默认 Redis 超时**：除 `venue-service`（已在 I-13 补齐）外，`gateway-service`、`user-service`、`booking-service` 的基础 `application.yaml` 均未配置 `spring.data.redis.timeout`；非 `local` 环境未覆写时会退回 Lettuce 默认 `60s`，Redis 抖动时易将请求线程长时间挂死。
2. **多 Key Redis 操作与 Lua 脚本不兼容 Redis Cluster**：
   - `booking-service` 的多时间片前置锁（`booking:slot:lock:{courtId}:{epoch}`）与已占片缓存（`booking:slot:occupied:{courtId}:{epoch}`）缺少 `{courtId}` Hash Tag，连选 2~4 片在 Cluster 下跨槽报 `CROSSSLOT`；
   - `user-service` 的 `rotate_refresh_session.lua` 同时操作 3 个不同 Key（`auth:session:{sid}`、`auth:refresh:{oldHash}`、`auth:refresh:{newHash}`），`revoke_current_session.lua` 在脚本内动态拼接并 `DEL` 未声明的 `auth:refresh:{hash}`，在 Redis Cluster 下刷新与退出会 100% 跨槽报错 `503`。

---

## 2. 核心改动

### 2.1 统一补齐基础配置 `spring.data.redis.timeout: 2s`
- [gateway-service/application.yaml](../../../gateway-service/src/main/resources/application.yaml)、[user-service/application.yaml](../../../user-service/src/main/resources/application.yaml)、[booking-service/application.yaml](../../../booking-service/src/main/resources/application.yaml) 均显式配置 `spring.data.redis.timeout: 2s`（至此 4 个使用 Redis 的服务基础配置全部齐平）。

### 2.2 `booking-service` 多时间片 Key 补齐 `{courtId}` Hash Tag
- [SlotRedisLockSupport.java](../../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/support/SlotRedisLockSupport.java)：锁 Key 统一为 `booking:slot:lock:{courtId}:{slotEpochSec}`；
- [OccupiedSlotCacheSupport.java](../../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/support/OccupiedSlotCacheSupport.java)：已占短缓存 Key 统一为 `booking:slot:occupied:{courtId}:{slotEpochSec}`；
- 同一笔预约仅允许同场地连续 1~4 片，带 `{courtId}` 后在 Redis Cluster 下全部落入同一槽位，确保多 Key Lua、`MGET` 与批量 `DEL` 零 `CROSSSLOT`。

### 2.3 `user-service` 刷新轮换与退出登录收敛为单 Key 原子 CAS Lua
- [revoke_current_session.lua](../../../user-service/src/main/resources/redis/revoke_current_session.lua)：改为严格单 Key 脚本（仅操作 `KEYS[1] = auth:session:{sid}`），原子读取 `refreshTokenHash` 并删除会话后返回该 Hash，不在 Lua 内动态拼 Key；
- [rotate_refresh_session.lua](../../../user-service/src/main/resources/redis/rotate_refresh_session.lua)：改为严格单 Key 原子 CAS 脚本（仅操作 `KEYS[1] = auth:session:{sid}`），校验会话存在、`sessionId` 与 `oldRefreshHash` 匹配且未过绝对截止时间后原子写入新会话 JSON；
- [RefreshSessionService.java](../../../user-service/src/main/java/com/sportsvenue/user/security/session/RefreshSessionService.java)：
  - `revokeCurrentSession` 在单 Key 原子删会话后，由 Java 尽力清理对应的 `auth:refresh:{hash}` 索引（即使索引清理瞬断，权威会话已删除，网关与刷新均直接 401 拒绝）；
  - `rotate` 先以剩余有效期预写新反查索引 `auth:refresh:{newHash}` → 执行单 Key Lua CAS 切换 `auth:session:{sid}` → CAS 成功则清理旧索引 `auth:refresh:{oldHash}`，CAS 失败（并发刷新或并发退出）则清理预写的新索引并返回空（401）。
  - 既不改变 `auth:session:{sid}` 键名（不影响 `gateway-service` 及现有登录态），又保证单次轮换与退出互斥 100% 严格原子且完全兼容 Redis Cluster。

---

## 3. 构建与实测验证

- **离线构建**：`mvn -o verify` 全部 7 个模块 `BUILD SUCCESS`；5 个后端服务重启后 `/actuator/health` 全部 `UP`。
- **认证单 Key 轮换与退出实测**（`user-service` 日志零异常）：
  - 登录 (`200`) → 单 Key 刷新轮换 (`200`，生成全新 `accessToken` 与 `refreshToken`) → 重复使用旧 `refreshToken` 直接返回 `401 AUTH_SESSION_STALE`；
  - 新 `accessToken` 访问 `GET /api/users/me` 返回 `200` → 单 Key 退出 `DELETE /api/auth/sessions/current` 返回 `204` → 退出后用新 `accessToken` 查资料与用新 `refreshToken` 刷新均立刻返回 `401 AUTH_SESSION_STALE`。
- **多片 `{courtId}` Hash Tag 预约实测**（`booking-service` 日志零异常）：
  - 连选 2 片预约 `POST /api/bookings` 返回 `200` → 另一账号请求重叠 2 片命中 `{courtId}` `MGET` 缓存直接拦截返回 `409 SLOT_ALREADY_OCCUPIED` → 取消测试订单返回 `200 CLOSED` 并经 RocketMQ `OrderClosed` 释放占片与清理缓存。

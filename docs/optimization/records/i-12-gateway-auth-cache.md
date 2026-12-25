# I-12 改造记录：网关鉴权共享 Redis 授权快照缓存与全写点主动失效

> **关联条目**：[known-issues.md](../known-issues.md) `I-12`、[roadmap.md](../roadmap.md) `I-12`  
> **完成时间**：2026-12-25  
> **涉及模块**：`user-service`、`gateway-service`（零表结构变更）

---

## 1. 改造前问题

- 除 5 个白名单路径与 `OPTIONS` 外，全平台所有受保护 API 请求在 [GatewayAuthenticationFilter.java](../../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayAuthenticationFilter.java) 均串行执行：
  1. Redis 校验 `EXISTS auth:session:{sid}`；
  2. 同步跨服务 HTTP 调 `user-service` `GET /internal/users/{userId}/authorization`；
  3. `user-service` 执行 2 次 MySQL 查询（`user_account` 主键 + `user_role` 关联查生效角色）。
- `user-service` 及其数据库成为全平台吞吐上限与单点放大器；本机 50 并发压测 `GET /api/users/me` 时即出现连接复用抖动导致的 502/503 错误。

---

## 2. 核心改动

### 2.1 `user-service`：共享 Redis 授权快照写入与 6 处变更点主动失效
- 新增 [AuthorizationSnapshotCacheService.java](../../../user-service/src/main/java/com/sportsvenue/user/security/authz/AuthorizationSnapshotCacheService.java)：
  - 共享 Key `auth:authz:{userId}`，Value 为与网关 `UserAuthorizationSnapshot` 对齐的轻量 JSON，TTL `300s ± 30s` 随机抖动防雪崩；
  - `putIfNewer` 通过单 Key Lua 脚本原子比较 `tokenVersion`，拒绝并发旧快照覆盖新版本（且单 Key 天然兼容 Redis Cluster）；
  - `evictAfterCommit` 在活跃事务内注册 `TransactionSynchronization.afterCommit()` 删除缓存，无事务时立即删除，失败仅记 `WARN` 不影响已提交事务。
- 回填点：[InternalAuthorizationService.java](../../../user-service/src/main/java/com/sportsvenue/user/auth/service/InternalAuthorizationService.java) 查库返回前调用 `putIfNewer` 回填共享缓存。
- 全部 6 处授权变更主动失效点：
  1. [AccountService.java](../../../user-service/src/main/java/com/sportsvenue/user/account/service/AccountService.java) `changeCurrentPhone`（换手机号递增 `token_version` 后立即失效）
  2. [AccountService.java](../../../user-service/src/main/java/com/sportsvenue/user/account/service/AccountService.java) `changeCurrentPassword`（改密递增 `token_version` 后立即失效）
  3. [AdminUserService.java](../../../user-service/src/main/java/com/sportsvenue/user/admin/service/AdminUserService.java) `updateUserStatus`（启停账号提交后失效）
  4. [AdminUserService.java](../../../user-service/src/main/java/com/sportsvenue/user/admin/service/AdminUserService.java) `setPlatformAdminRole`（授/撤管理员角色提交后失效）
  5. [MembershipService.java](../../../user-service/src/main/java/com/sportsvenue/user/membership/service/MembershipService.java) `activateMerchantMembership`（授予 `MERCHANT` 角色提交后失效）
  6. [PlatformAdminInitializer.java](../../../user-service/src/main/java/com/sportsvenue/user/config/PlatformAdminInitializer.java) `initializeIfAbsent`（启动升级管理员账号提交后失效）

### 2.2 `gateway-service`：响应式并发查缓存与版本防旧值穿透
- 新增 [ReactiveAuthorizationCache.java](../../../gateway-service/src/main/java/com/sportsvenue/gateway/security/authz/ReactiveAuthorizationCache.java)：响应式读取 `auth:authz:{userId}`，未命中或 JSON 异常返回 `Optional.empty()` 触发回源；Redis 故障继续按 Fail-Closed 向上抛异常触发 503。
- 修改 [GatewayAuthenticationFilter.java](../../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayAuthenticationFilter.java)：
  - `resolveAuthorization` 通过 `Mono.zip(sessionChecker.sessionExists(...), authorizationCache.findCached(...))` 单 RTT 并发查 Redis（避免跨 Key `MGET` 未来在 Redis Cluster 下的 `CROSSSLOT` 风险）；
  - 缓存命中且 `parsed.tokenVersion() <= cached.tokenVersion()` 时直接评估放行或拦截（**0 次内部 HTTP、0 次 MySQL**）；
  - 若 `parsed.tokenVersion() > cached.tokenVersion()`（合法新会话遇偶发滞后旧快照），自动穿透回源 `user-service` 刷新缓存不误杀新会话。

---

## 3. 改造前后 JMeter 实测对比

- **测试计划**：[i12-gateway-auth.jmx](../../../perf/jmx/i12-gateway-auth.jmx)（`GET /api/users/me`，20 个独立账号 JWT 轮询，HTTP Keep-Alive 复用）
- **压测参数**：预热 10 线程 5 秒；正式采样 **50 线程、3 秒 Ramp-up、持续 20 秒**（改造前后完全同参数）
- **说明**：`GET /api/users/me` 业务本身仍需访问 `user-service` 与 1 次主键 SQL，实测收益纯来自消除网关鉴权层每次额外的 1 次内部 HTTP + 2 次 MySQL（若访问 `venue`/`booking`/`order` 接口，`user-service` 穿透流量降至 0）。

| 指标 | 改造前（无缓存穿透） | 改造后（共享 Redis 缓存） | 变化 |
| :--- | :---: | :---: | :---: |
| 20 秒样本数（Samples） | `23,483` | `35,172` | **+49.8%** |
| 吞吐量（TPS） | `1,186.61 req/s` | `1,775.83 req/s`（稳态 `1,874.3/s`） | **+49.7%** |
| 错误率（Error%） | `0.06%`（15 次：9×502 + 6×503） | **`0.00%`（0 次）** | **归零** |
| 平均响应时间（Avg） | `38.99 ms` | `26.00 ms` | **-33.3%** |
| P50 延迟 | `35 ms` | `25 ms` | **-28.6%** |
| P95 延迟 | `69 ms` | `38 ms` | **-44.9%** |
| P99 延迟 | `170 ms` | **`46 ms`** | **-72.9%** |
| Max 延迟 | `362 ms` | `159 ms` | **-56.1%** |

---

## 4. 构建与安全实时性验证

- **离线全模块构建**：`mvn -o verify` 全部 7 个模块 `BUILD SUCCESS`。
- **端到端主动失效实测**：
  1. 同一测试账号双端登录取得 `tokenA` 与 `tokenB`，`tokenB` 调 `GET /api/users/me` 返回 `200 SUCCESS`（写入 `auth:authz:{userId}`）；
  2. `tokenA` 调 `PATCH /api/users/me/password` 改密返回 `204`；
  3. 立即用 `tokenB` 调 `GET /api/users/me`，网关**即刻返回 `401 AUTH_SESSION_STALE`**（未被 5 分钟缓存放行）；
  4. 使用新密码重新登录取得 `tokenC` 调 `GET /api/users/me`，正常返回 `200 SUCCESS`。

# I-15 改造记录：网关分级限流、代理超时/空闲驱逐、内部 HTTP 连接池与非核心调用隔离

> **关联条目**：[known-issues.md](../known-issues.md) `I-15`、[roadmap.md](../roadmap.md) `I-15`  
> **完成时间**：2026-12-26  
> **涉及模块**：`gateway-service`、`booking-service`、`venue-service`、`order-service`（零表结构变更、零新增第三方依赖）

---

## 1. 改造前问题

1. **网关无限流保护**：登录/注册/刷新令牌等高开销 BCrypt 接口以及预约提交/支付/取消等核心交易写接口完全裸露，易被单 IP 或单账号脚本突发压垮。
2. **网关缺少代理超时与 Netty 空闲连接驱逐**：
   - `spring.cloud.gateway.server.webflux.httpclient` 未配置 `connect-timeout` / `response-timeout` 与连接池空闲驱逐，下游卡死会无限期挂起网关请求；
   - `userServiceWebClient` 使用默认 `HttpClient.create()`，无连接超时与空闲连接驱逐，下游 Tomcat 60s 主动关闭空闲 Keep-Alive 连接后复用易抛 `PrematureCloseException` 导致误报 `503 AUTH_STATE_UNAVAILABLE`。
3. **4 处内部 `RestClient` 均使用 `SimpleClientHttpRequestFactory`**：底层 `HttpURLConnection` 隐式 Keep-Alive 池默认每主机上限仅 5 条连接，高并发下反复建连/断连，且连接超时与读超时混用同一 5s 阈值。
4. **`order-service` 非核心昵称补全缺超时与并发隔离**：`UserProfileClient` 与核心商家成员鉴权共用 5s+5s `userServiceRestClient` 且无并发上限，`user-service` 抖动时会拖垮 `order-service` Tomcat 工作线程池。

---

## 2. 核心改动

### 2.1 `gateway-service`：Redis 令牌桶限流 + 代理超时与 Netty 空闲连接驱逐
- 新增 [token_bucket_rate_limit.lua](../../../gateway-service/src/main/resources/redis/token_bucket_rate_limit.lua)（单 Key Lua 令牌桶，由 Java `Clock` 传入 `nowMs`，兼容 Redis 3.0 ~ 7.x 与 Redis Cluster）、[GatewayRateLimitProperties.java](../../../gateway-service/src/main/java/com/sportsvenue/gateway/config/GatewayRateLimitProperties.java) 与 [GatewayRateLimitFilter.java](../../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayRateLimitFilter.java)（`Order = -90`，位于 `GatewayAuthenticationFilter (-100)` 之后）：
  - **认证高开销组**（`POST /api/auth/sessions`、`POST /api/users`、`POST /api/auth/tokens/refresh`）：按客户端 TCP 对端 IP 限流（默认 `20 req/s`、突发 `40`）；
  - **交易写接口组**（`POST /api/bookings`、`POST /api/bookings/*/cancel`、`POST /api/orders/*/pay`、`POST /api/orders/*/cancel`）：按网关已验签可信 `X-User-Id` 限流（默认 `15 req/s`、突发 `30`），单账号超限互不影响；
  - 超限统一返回 `HTTP 429`、`ApiResult` JSON（`code = "RATE_LIMITED"`）及 `Retry-After` 响应头；Redis 异常按 Fail-Open 放行不误杀正常流量；支持 `gateway.rate-limit.enabled` 开关与配置热调。
- [gateway-service/application.yaml](../../../gateway-service/src/main/resources/application.yaml)：为代理 `httpclient` 配置 `connect-timeout: 2000`、`response-timeout: 10s`、`pool.max-connections: 256`、`max-idle-time: 30s`、`max-life-time: 5m`、`eviction-interval: 15s`（早于下游 Tomcat 默认 60s 主动驱逐空闲连接）。
- [GatewaySecurityConfiguration.java](../../../gateway-service/src/main/java/com/sportsvenue/gateway/config/GatewaySecurityConfiguration.java)：为 `userServiceWebClient` 配置独立 Netty `ConnectionProvider`（`maxConnections=64`、`maxIdleTime=30s`、`maxLifeTime=5m`、`evictInBackground=15s`）与 `CONNECT_TIMEOUT_MILLIS=2000`。

### 2.2 三业务服务内部 `RestClient` 升级连接池 + `UserProfileClient` 独立短超时与并发舱壁
- [VenueServiceClientConfiguration.java](../../../booking-service/src/main/java/com/sportsvenue/booking/config/VenueServiceClientConfiguration.java)、[OrderServiceClientConfiguration.java](../../../booking-service/src/main/java/com/sportsvenue/booking/config/OrderServiceClientConfiguration.java)、[venue UserServiceClientConfiguration.java](../../../venue-service/src/main/java/com/sportsvenue/venue/config/UserServiceClientConfiguration.java)、[order UserServiceClientConfiguration.java](../../../order-service/src/main/java/com/sportsvenue/order/config/UserServiceClientConfiguration.java)：
  - 统一将 `SimpleClientHttpRequestFactory` 替换为 JDK 21 + Spring 6.2 原生 `JdkClientHttpRequestFactory`（`HTTP/1.1`、突破 5 连接池上限、JDK 21 默认 30s 空闲驱逐，连接超时独立收敛为 `<= 2s`、读超时保留配置项）。
- [UserServiceClientProperties.java](../../../order-service/src/main/java/com/sportsvenue/order/config/UserServiceClientProperties.java)、[order-service/application.yaml](../../../order-service/src/main/resources/application.yaml)、[UserMembershipClient.java](../../../order-service/src/main/java/com/sportsvenue/order/order/support/UserMembershipClient.java)、[UserProfileClient.java](../../../order-service/src/main/java/com/sportsvenue/order/order/support/UserProfileClient.java)：
  - 为 `UserProfileClient` 拆分独立 `@Qualifier("userProfileRestClient")`（`profile-connect-timeout: 1s`、`profile-read-timeout: 1500ms`），并增加并发信号量舱壁（`Semaphore(16)`，`tryAcquire()` 失败立即降级返回空映射），彻底隔离非核心昵称补全与订单主交易线程。

---

## 3. 构建与实测验证

- **离线构建**：`mvn -o verify` 全部 7 个模块 `BUILD SUCCESS`（零新增外部依赖）。
- **服务健康**：5 个后端服务重启后 `/actuator/health` 全部 `UP`，`gateway-service` 日志零 Redis 脚本异常。
- **网关限流实测**：
  - **认证组（IP 限流，`burst=40 / rate=20/s`）**：快速突发 55 次 `POST /api/auth/tokens/refresh` → 前 `49` 次放行，超限 `6` 次精准返回 `HTTP 429`、`Retry-After: 1` 及 `{"code":"RATE_LIMITED","message":"请求过于频繁，请稍后再试","data":null}`；
  - **交易写组（`X-User-Id` 限流，`burst=30 / rate=15/s` + 账号隔离）**：用户 A 突发 45 次 `POST /api/bookings` → 放行 `39` 次、限流 `6` 次 `HTTP 429`（`Retry-After: 1`）；同一时刻用户 B 请求同一接口未被限流（正常到达下游返回 `400 INVALID_BOOKING_REQUEST`）。
- **跨服务连接池链路实测**：通过网关调用 `POST /api/bookings`（`booking -> order`）→ `GET /api/orders/{id}` → `POST /api/orders/{id}/cancel` 全部返回 `200` 且订单状态收敛为 `CLOSED`。

# I-17 改造记录：历史幂等/消息表过期清理、`X-Request-Id`/MDC 追踪与基础运行监控指标

> **关联条目**：[known-issues.md](../known-issues.md) `I-17`、[roadmap.md](../roadmap.md) `I-17`  
> **完成时间**：2026-12-26  
> **涉及模块**：`common`、`gateway-service`、`user-service`、`venue-service`、`booking-service`、`order-service`（零表结构变更、零新增外部依赖）

---

## 1. 改造前问题

1. **历史幂等表与消息表无过期清理持续膨胀**：`booking_idempotency`、`order_idempotency`（`expires_at` 仅写不读）、`message_outbox` 与 `message_inbox` 均无定期清理任务，长期运行持续增长拖慢查询并浪费磁盘。
2. **全链路缺少 `X-Request-Id` 与 MDC 日志关联，审计表 `trace_id` 全为 `null`**：跨网关、业务服务与内部 HTTP 调用日志无法按单次请求串联，且 `admin_audit_log.trace_id`、`venue_audit_log.trace_id` 硬编码为 `null`。
3. **缺少基础运行与积压监控指标**：5 个服务 Actuator 仅暴露 `health,info`，无法查看接口延迟、JVM/连接池状态及补偿任务/发件箱/收件箱积压与死信数量。

---

## 2. 核心改动

### 2.1 `X-Request-Id` / MDC 全链路透传与审计表 `trace_id` 填充（严格不在 `ApiResult` JSON 增加 `traceId`）
- **`common` 模块自动装配**：
  - 新增 [RequestIdContext.java](../../../common/src/main/java/com/sportsvenue/common/web/RequestIdContext.java)（白名单正则 `^[A-Za-z0-9._-]{1,64}$` 清洗防日志注入与越长，非法或缺失时生成 32 位小写无连字符 UUID）、[RequestIdServletFilter.java](../../../common/src/main/java/com/sportsvenue/common/web/RequestIdServletFilter.java)（注入 SLF4J MDC `requestId`、回写 `X-Request-Id` 响应头并 `finally` 清理）与 [RequestIdClientHttpRequestInterceptor.java](../../../common/src/main/java/com/sportsvenue/common/web/RequestIdClientHttpRequestInterceptor.java)；
  - 更新 [CommonWebAutoConfiguration.java](../../../common/src/main/java/com/sportsvenue/common/web/CommonWebAutoConfiguration.java)：为所有 Servlet 微服务自动注册高优先级 `RequestIdServletFilter` 与 `RestClientCustomizer`（自动向所有跨服务 `RestClient` 请求注入 `X-Request-Id`）。
- **`gateway-service`**：
  - 新增 [GatewayRequestIdFilter.java](../../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayRequestIdFilter.java)（`Order = HIGHEST_PRECEDENCE + 1`），清洗/生成 `X-Request-Id` 透传下游并通过 `beforeCommit` 保证对外严格返回单份 `X-Request-Id` 响应头；
  - 更新 [GatewayAuthenticationFilter.java](../../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayAuthenticationFilter.java) 与 [UserAuthorizationClient.java](../../../gateway-service/src/main/java/com/sportsvenue/gateway/security/authz/UserAuthorizationClient.java)，向 `user-service` 授权反查内部请求透传 `X-Request-Id`。
- **审计留痕与日志格式**：
  - [AdminAuditService.java](../../../user-service/src/main/java/com/sportsvenue/user/audit/service/AdminAuditService.java) 与 [VenueAuditService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/audit/service/VenueAuditService.java) 改为写入 `RequestIdContext.currentRequestId()`；
  - 全 5 个服务 `application.yaml` 统一配置 `logging.pattern.level: "%5p [req=%X{requestId:-}]"`。

### 2.2 历史幂等表与消息表定时分批清理（严禁误删进行中或死信记录）
- **`booking-service`**：
  - [BookingIdempotencyMapper.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingIdempotencyMapper.java) 新增 `deleteExpiredTerminalBatch`（仅删 `operation_status IN ('SUCCEEDED', 'FAILED') AND expires_at < nowUtc LIMIT batchSize`，严格保留 `PROCESSING`/`COMPENSATING`）；
  - [MessageInboxMapper.java](../../../booking-service/src/main/java/com/sportsvenue/booking/inbox/mapper/MessageInboxMapper.java) 新增 `deleteDoneBeforeBatch`（仅删 `process_status = 'DONE'` 且超过 30 天保留期的记录，严格保留 `PROCESSING`/`RETRY`）；
  - 新增 [BookingCleanupProperties.java](../../../booking-service/src/main/java/com/sportsvenue/booking/config/BookingCleanupProperties.java) 与 [BookingHistoryCleanupService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingHistoryCleanupService.java)（每小时按 `500 行 × 最多 20 批` 有界清理并累计删除计数指标）。
- **`order-service`**：
  - [OrderIdempotencyMapper.java](../../../order-service/src/main/java/com/sportsvenue/order/order/mapper/OrderIdempotencyMapper.java) 新增 `deleteExpiredTerminalBatch`（仅删过期终态 `SUCCEEDED`/`FAILED`，保留 `PROCESSING`）；
  - [MessageOutboxMapper.java](../../../order-service/src/main/java/com/sportsvenue/order/outbox/mapper/MessageOutboxMapper.java) 新增 `deleteSentBeforeBatch`（仅删 `publish_status = 'SENT'` 且超过 14 天保留期的记录，严格保留 `PENDING`/`SENDING`/`RETRY` 与 `DEAD` 死信供排查）；
  - 新增 [OrderCleanupProperties.java](../../../order-service/src/main/java/com/sportsvenue/order/config/OrderCleanupProperties.java) 与 [OrderHistoryCleanupService.java](../../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderHistoryCleanupService.java)。
- 注：本次未变更本地表结构；若生产库体量增长至百万级，可按需在线补充 `(operation_status, expires_at)` 与 `(process_status, processed_at)` 清理索引。

### 2.3 Actuator 指标暴露与核心积压/限流 Micrometer 指标
- [ServiceSecurityAutoConfiguration.java](../../../common/src/main/java/com/sportsvenue/common/auth/config/ServiceSecurityAutoConfiguration.java) 放行内部端口 `GET /actuator/metrics` 与 `/actuator/metrics/**`；全 5 个服务 `application.yaml` 将暴露范围调整为 `health,info,metrics`（基于内置 Micrometer 零外部依赖，开箱提供 JVM、连接池、HTTP 请求耗时/吞吐等指标）。
- 新增后台每 30 秒刷新内存计数（指标抓取零 SQL）的业务积压与运行指标：
  - [BookingMetricsCollector.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/support/BookingMetricsCollector.java)：`sportsvenue.booking.compensation.backlog`（`status=PENDING|RETRYING|DEAD`）、`sportsvenue.booking.inbox.backlog`（`status=PROCESSING|RETRY`）及 `sportsvenue.booking.cleanup.deleted`；
  - [OrderMetricsCollector.java](../../../order-service/src/main/java/com/sportsvenue/order/outbox/support/OrderMetricsCollector.java)：`sportsvenue.order.outbox.backlog`（`status=PENDING|SENDING|RETRY|DEAD`）及 `sportsvenue.order.cleanup.deleted`；
  - [GatewayRateLimitFilter.java](../../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayRateLimitFilter.java)：新增 `sportsvenue.gateway.rate_limit.rejected`（`group=auth|trade`）。

---

## 3. 构建与实测验证

- **离线构建**：`mvn -o clean install` 全 7 个模块 `BUILD SUCCESS`，5 个服务重启后 `/actuator/health` 全部 `UP`。
- **`X-Request-Id` 与 MDC 实测**：
  - 未传 `X-Request-Id` 访问 `GET /api/users/me` → 自动生成 32 位 UUID 并严格返回单份 `X-Request-Id` 响应头，且 `ApiResult` JSON 严格不含 `traceId`；
  - 传入合法 `X-Request-Id: single-hdr-200`（代理 200）与 `single-hdr-401`（网关 401）→ 均严格回显单份 `X-Request-Id` 响应头；
  - 传入非法字符 `bad<script>alert(1)` → 自动清洗替换为安全 32 位 UUID；
  - 服务日志已统一按 `INFO [req=...]` 格式输出，跨服务预约建单/取消全链路通过。
- **历史表定时清理实测**：启动 60 秒后定时任务自动触发，实测首轮精准清理过期终态记录 `booking_idempotency=17 行`、`order_idempotency=27 行`、`message_outbox(SENT)=10 行`（`message_inbox=0 行`，进行中与 `DEAD` 记录完整保留）。
- **Actuator 指标实测**：
  - 5 个服务 `/actuator/metrics` 全部返回 `200`（分别暴露 `44` / `90` / `90` / `96` / `93` 项指标）；
  - `sportsvenue.booking.compensation.backlog`、`sportsvenue.booking.inbox.backlog`、`sportsvenue.booking.cleanup.deleted`、`sportsvenue.order.outbox.backlog`、`sportsvenue.order.cleanup.deleted` 均正常返回状态标签与实时计数。

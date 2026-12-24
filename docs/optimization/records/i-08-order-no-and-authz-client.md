# I-08：订单冲突异常防泄露、单号防碰撞与网关授权反查 Fail-Closed 加固

## 1. 解决的问题
1. **订单冲突兜底直出底层 SQL 异常**：`OrderService` 的 4 处重复键冲突恢复方法（建单、支付、取消、退款）兜底时直接拼接 `originalException.getMostSpecificCause().getMessage()` 抛出 `OrderConflictException`，经 `ApiExceptionHandler`（及 `booking-service` 透传）暴露底层 MySQL 表名与唯一索引名。
2. **多实例下 `orderNo`/`refundNo` 雪花取模同秒碰撞**：`buildOrderNo` 与 `buildRefundNo` 原对雪花 ID 执行 `Math.floorMod(id, 1_000_000L)` 仅保留 6 位数字。多实例部署时（不同 `datacenterId`/`workerId` 组合），特定节点差值与毫秒差会令高位差恰好成为 `1_000_000` 的整数倍，低流量同秒内有 50% 概率精确撞上 `uk_orders_order_no` / `uk_refund_no` 唯一索引，直接导致建单/退款失败并触发第 1 项 SQL 泄露。
3. **网关授权反查将非业务 404 与空 2xx 误判为用户不存在**：`UserAuthorizationClient.fetchAuthorization` 原对任意 404 直接释放响应体返回 `Mono.empty()`（未校验业务码 `USER_NOT_FOUND`）；对空响应体 2xx（如 204 或空 body 200），`bodyToMono` 发出 `Mono.empty()` 跳过 `flatMap` 校验。两者均被网关当成“账号不存在”返回 `401 AUTH_SESSION_STALE` 强制踢下线，违背 Fail-Closed 应返 `503 AUTH_STATE_UNAVAILABLE` 的原则。

## 2. 改造内容
- **屏蔽底层 SQL 异常消息，仅留服务端日志**：
  - [OrderService.java](../../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L336-L338)、[L685-L687](../../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L685-L687)、[L896-L898](../../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L896-L898)、[L1039-L1041](../../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L1039-L1041)：4 处冲突兜底改为服务端 `log.warn` 记录底层原因，客户端统一返回固定安全业务提示文案（`"订单xxx发生并发冲突，请刷新后重试"`）。
- **单号嵌入完整雪花 ID 消除取模碰撞**：
  - [OrderService.java](../../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L1318-L1320) 与 [RefundRecordService.java](../../../order-service/src/main/java/com/sportsvenue/order/refund/service/RefundRecordService.java#L98-L100)：去除 `% 1_000_000`，改为 `"ORD" + yyyyMMddHHmmss + Long.toUnsignedString(orderId)` 与 `"RFD" + yyyyMMddHHmmss + Long.toUnsignedString(refundId)`（总长 36 字符，严格满足 `order_no`/`refund_no VARCHAR(40)` 且兼容现有右前缀检索），多实例下碰撞概率降为 0。
- **收紧 `UserAuthorizationClient` 404 与空 2xx 判定**：
  - [UserAuthorizationClient.java](../../../gateway-service/src/main/java/com/sportsvenue/gateway/security/authz/UserAuthorizationClient.java#L35-L67)：
    - 收到 404 时解析 `AuthorizationApiResponse` 并前置 `.switchIfEmpty(Mono.error(...))`，**仅 `code == "USER_NOT_FOUND"`** 才返回 `Mono.empty()`（触发 401），空 404 / HTML 404 / 非业务 JSON 404 均抛出异常走 Fail-Closed 503；
    - 收到 2xx 时在 `bodyToMono` 后立即挂 `.switchIfEmpty(Mono.error(...))`，空响应体同样走 Fail-Closed 503。

## 3. 前后行为对比

| 场景 | 改造前 | 改造后 |
| :--- | :--- | :--- |
| 订单表唯一约束兜底冲突 | 客户端直接收到 `Duplicate entry '...' for key 'orders.uk_...'` | 客户端仅收到安全业务提示，底层细节仅落服务端 `WARN` 日志 |
| 多实例同秒生成订单号/退款号 | 取模 `1_000_000` 存在精确碰撞风险 | 嵌入完整 64 位雪花 ID（36 字符 ≤ `VARCHAR(40)`），零碰撞 |
| 网关反查 `user-service` 遇非业务 404 / 空 2xx | 返回 `Mono.empty()`，网关误踢用户下线（`401 AUTH_SESSION_STALE`） | 抛出异常触发 Fail-Closed（`503 AUTH_STATE_UNAVAILABLE`），仅 `code=USER_NOT_FOUND` 返 401 |

## 4. 构建验证
- `mvn -o verify`：全 7 个 Maven 模块均 `BUILD SUCCESS`。

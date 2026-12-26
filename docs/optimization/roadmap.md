# 后端问题对应解决方案

> **说明**：与 [known-issues.md](known-issues.md) 中的 `I-01` ~ `I-17` 一一对应。每个问题的具体解决方案在实际解决并验证后据实填入；改造前后实测数据见 `records/`。

---

### I-01：数据库缺少二级索引、绕过已有索引与前导通配符查询
- **状态**：已解决
- **1. 消除核心写表 InnoDB 全表 Next-Key 锁**：
  - `sports_venue_booking_db.occupancy_slot` 新增 `KEY idx_occupancy_booking_status (booking_id, occupancy_status)`；
  - `sports_venue_booking_db.booking_idempotency` 新增 `KEY idx_booking_idem_booking_status (booking_id, operation_status)`；
  - `sports_venue_order_db.message_outbox` 新增 `KEY idx_outbox_status_next (publish_status, next_attempt_at, deliver_after, created_at)`。
  - **涉及文件**：[20261223_i01_write_lock_indexes.sql](../../database/migrations/20261223_i01_write_lock_indexes.sql)、[booking-service.sql](../../database/booking-service.sql)、[order-service.sql](../../database/order-service.sql)、[database/README.md](../../database/README.md)
- **2. 改写绕过唯一守卫索引的 3 处查询 SQL（无需改表）**：
  - `BookingMapper.countActiveUnpaidByUserId` 改用 `WHERE active_unpaid_user_guard = #{userId}` 命中 `uk_booking_active_unpaid_user`；
  - `PaymentRecordMapper.findSucceededByOrderId` 改用 `WHERE successful_order_guard = #{orderId} LIMIT 1` 命中 `uk_payment_success_guard`；
  - `RefundRecordMapper.findSucceededByOrderId` 改用 `WHERE successful_order_guard = #{orderId} LIMIT 1` 命中 `uk_refund_success_guard`。
  - **涉及文件**：[BookingMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingMapper.java#L16-L21)、[PaymentRecordMapper.java](../../order-service/src/main/java/com/sportsvenue/order/payment/mapper/PaymentRecordMapper.java#L36-L43)、[RefundRecordMapper.java](../../order-service/src/main/java/com/sportsvenue/order/refund/mapper/RefundRecordMapper.java#L40-L49)
- **3. 为定时扫表与三端高频分页补齐 14 条二级索引**：
  - `booking` 新增 `idx_booking_user_created`、`idx_booking_status_expires`、`idx_booking_status_updated`（同时 `findStaleOrderPending` 改用 `updated_at` 复用索引）；`booking_compensation_task` 新增 `idx_comp_task_status_next`；
  - `orders` 新增 `idx_orders_status_deadline`、`idx_orders_user_created`、`idx_orders_merchant_created`、`idx_orders_created`；
  - `venue` 将 `idx_venue_merchant` 扩展为 `idx_venue_merchant_created` 并新增 `idx_venue_public_filter`；`price_rule` 将 `idx_price_venue` 扩展为 `idx_price_venue_calendar`；`merchant` 新增 `idx_merchant_status_created`；
  - `user_account` 新增 `idx_user_status_created`；`user_role` 新增 `idx_user_role_role_status`。
  - **涉及文件**：[20261224_i01_query_and_schedule_indexes.sql](../../database/migrations/20261224_i01_query_and_schedule_indexes.sql)、[booking-service.sql](../../database/booking-service.sql)、[order-service.sql](../../database/order-service.sql)、[venue-service.sql](../../database/venue-service.sql)、[user-service.sql](../../database/user-service.sql)、[database/README.md](../../database/README.md)、[BookingMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingMapper.java#L224-L238)
- **4. 右前缀匹配改写、价格规则 SQL 下推与分页最大页码限制**：
  - `OrderService.listAdminOrders` 的 `orderNo` 改为带 `ESCAPE '!'` 转义的右前缀匹配，命中 `uk_orders_order_no`；
  - `PublicVenueService.listPublicVenues` 的 `city`/`district` 与 `AdminUserService.listUsers` 的 `phone` 改为右前缀匹配（`keyword`/`nickname` 保留包含匹配），并同步 [user-service-v1.yaml](../../user-service/src/main/resources/static/openapi/user-service-v1.yaml#L277-L281) 描述；
  - `PriceRuleService` 的 `listPriceRulesForBookingDate` 与 `listPriceRulesForDiscovery` 将 `calendar_scope`/`weekday`/`business_date` 条件下推到 SQL，命中 `idx_price_venue_calendar`；
  - 4 个服务全部 11 个分页入口统一限制 `page <= 1000`。
  - **涉及文件**：[OrderService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L478-L488)、[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L223-L228)、[PublicVenueService.java](../../venue-service/src/main/java/com/sportsvenue/venue/discovery/service/PublicVenueService.java#L87-L92)、[PriceRuleService.java](../../venue-service/src/main/java/com/sportsvenue/venue/pricing/service/PriceRuleService.java#L123-L170)、[AdminUserService.java](../../user-service/src/main/java/com/sportsvenue/user/admin/service/AdminUserService.java#L81-L84) 及 7 个 `@Validated` 分页 Controller。
- **效果记录**：[i-01-db-indexes.md](records/i-01-db-indexes.md)

### I-02：建单/退款回调状态机缺口、`OrderServiceClient` 4xx 误判与宽限期慢请求竞态
- **状态**：已解决（按最小改动方案仅修改 `booking-service`，未变动 `order-service` 契约与表结构）
- **1. 收紧 `OrderServiceClient` 4xx 分类与 404 业务码校验**：
  - `createOrder` 仅对 `400`/`409`/`422` 且响应体包含非空业务 `code`（且非 `ORDER_CREATION_IN_PROGRESS`）的响应返回 `Rejected`，其余 `401`/`403`/`408`/`429`/`404` 及无业务 `code` 响应一律归为 `Unknown` 走补偿对账；
  - `getOrderByBookingId` 收到 `404` 时解析响应体，仅 `code == "ORDER_NOT_FOUND"` 返回 `NotFound`，其余非业务 `404` 返回 `Unavailable`；
  - `refundOrder` 对齐收紧，仅 `400`/`409`/`422` 或业务 `404(ORDER_NOT_FOUND)` 且含非空业务 `code`（非 `ORDER_REFUND_IN_PROGRESS`）才判 `Rejected`。
  - **涉及文件**：[OrderServiceClient.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/support/OrderServiceClient.java#L73-L210)
- **2. 加固 `BookingService` 建单与退款回调的状态机 CAS 校验**：
  - `CreateOrderOutcome.Succeeded` 改为 `markPendingPaymentByVersion` 并校验 `updated == 1`；若 `0` 行则回滚并回查最新预约：已同单 `PENDING_PAYMENT`/`CONFIRMED` 正常返回，已处于 `CREATE_FAILED`/关闭终态记 `ERROR` 告警并抛 `BOOKING_STATE_CONFLICT`（拒绝返回幽灵单），其余转补偿；
  - `CreateOrderOutcome.Rejected` 改为先 `markCreateFailedByVersion` 校验 `updated == 1` 再删 `occupancy_slot` 与更新幂等状态；`0` 行直接回滚不碰占片，补写对账任务并抛 `BOOKING_STATE_CONFLICT`；
  - `RefundOrderOutcome.Rejected` 校验 `revertCancelPendingToConfirmedByVersion == 1` 才写幂等 `FAILED` 并抛业务冲突，`0` 行回滚并复核最新状态（已 `CANCELLED` 返回取消结果，否则转补偿）。
  - **涉及文件**：[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L498-L590)、[L912-L1038](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L912-L1038)
- **3. 建单与退款宽限期解耦并放大安全阈值**：
  - `BookingCompensationProperties` 与 `application.yaml` 将 `order-create-grace-seconds` 默认值调为 `60s`，新增独立的 `order-refund-grace-seconds`（默认 `60s`）；
  - `BookingCompensationService` 引入 `effectiveGraceSeconds`，保底不低于 `max(30s, orderServiceTimeout * 3)`。
  - **涉及文件**：[BookingCompensationProperties.java](../../booking-service/src/main/java/com/sportsvenue/booking/config/BookingCompensationProperties.java#L17-L20)、[application.yaml](../../booking-service/src/main/resources/application.yaml#L44-L47)、[BookingCompensationService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java#L392-L394)、[L673-L675](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java#L673-L675)、[L816-L822](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java#L816-L822)
- **效果记录**：[i-02-booking-order-consistency.md](records/i-02-booking-order-consistency.md)

### I-03：`BigDecimal` 科学计数法 CPU/OOM DoS
- **状态**：已解决
- **1. 调整 `normalizeMoney` 校验顺序**：
  - `BookingService.normalizeMoney` 与 `OrderService.normalizeMoney` 先执行 O(1) 的 `raw.compareTo(BigDecimal.ZERO) < 0 || raw.compareTo(MAX_AMOUNT) > 0` 范围校验，拦下所有大指数与越界值；再执行 `stripTrailingZeros()` 校验 `scale <= 2`，最后调用 `stripped.setScale(2, RoundingMode.UNNECESSARY)`。
  - **涉及文件**：[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L1208-L1220)、[OrderService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L1169-L1181)
- **2. 请求 DTO 补齐 `@DecimalMax("9999999999.99")`**：
  - 在预约创建、模拟支付与内部建单 4 个 DTO 的金额字段补齐 `@DecimalMax`，在参数校验层即拦截超大科学计数法金额。
  - **涉及文件**：[CreateBookingRequest.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/dto/CreateBookingRequest.java#L27-L30)、[PayOrderRequest.java](../../order-service/src/main/java/com/sportsvenue/order/order/dto/PayOrderRequest.java#L12-L16)、[InternalCreateOrderRequest.java](../../order-service/src/main/java/com/sportsvenue/order/order/dto/InternalCreateOrderRequest.java#L41-L45)、[InternalOrderSlotRequest.java](../../order-service/src/main/java/com/sportsvenue/order/order/dto/InternalOrderSlotRequest.java#L20-L24)
- **效果记录**：[i-03-bigdecimal-dos.md](records/i-03-bigdecimal-dos.md)

### I-04：全局异常处理器吞掉权限与标准 MVC 4xx 异常，且 500 缺少排障日志
- **状态**：已解决
- **1. 新增高优先级安全异常处理器**：
  - 在 `common.auth.support` 新增 `SecurityApiExceptionHandler`（`@RestControllerAdvice` + `Ordered.HIGHEST_PRECEDENCE`），由 `ServiceSecurityAutoConfiguration` 按 Servlet + Spring Security 条件自动注册，优先处理 `AccessDeniedException`（返回 `403 FORBIDDEN`）与 `AuthenticationException`（返回 `401 AUTH_INVALID_TOKEN`），避免被通用 500 兜底吞掉。
  - **涉及文件**：[SecurityApiExceptionHandler.java](../../common/src/main/java/com/sportsvenue/common/auth/support/SecurityApiExceptionHandler.java)、[ServiceSecurityAutoConfiguration.java](../../common/src/main/java/com/sportsvenue/common/auth/config/ServiceSecurityAutoConfiguration.java#L65-L69)
- **2. 补齐标准 MVC 4xx 处理与 500 排障日志**：
  - `ApiExceptionHandler` 新增 `MissingServletRequestParameterException`（400）、`HandlerMethodValidationException`（400）、`NoResourceFoundException`（404）、`HttpRequestMethodNotSupportedException`（405）与 `HttpMediaTypeNotSupportedException`（415）处理；
  - `handleUnexpected` 注入 `HttpServletRequest`，记录 `method`、`path`（仅 URI 路径，不含查询串/请求头/请求体）与完整异常堆栈。
  - **涉及文件**：[ApiExceptionHandler.java](../../common/src/main/java/com/sportsvenue/common/web/ApiExceptionHandler.java#L77-L202)
- **效果记录**：[i-04-exception-handler.md](records/i-04-exception-handler.md)

### I-05：网关错误边界覆盖下游转发链、`/internal/**` 封堵失效，缺统一错误处理器与 CORS
- **状态**：已解决
- **1. 收缩 `GatewayAuthenticationFilter` 的 `.onErrorResume(...)` 作用域**：
  - 将会话与权威授权校验提取为 `resolveAuthorization(parsed)`，`.onErrorResume` 仅捕获该校验链异常并返回 `503 AUTH_STATE_UNAVAILABLE`；下游转发 `forwardAuthorized -> chain.filter(...)` 移至外层 `.flatMap(...)`，下游故障不再误报为认证服务不可用。
  - **涉及文件**：[GatewayAuthenticationFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayAuthenticationFilter.java#L106-L176)
- **2. 将 `/internal/**` 封堵升级为 WebFlux `WebFilter`**：
  - `InternalPathBlockFilter` 从 `GlobalFilter` 改为 `WebFilter, Ordered`（`Ordered.HIGHEST_PRECEDENCE`），在路由匹配前直接拦截 `/internal` 与 `/internal/**`，返回 `403 FORBIDDEN` `ApiResult`。
  - **涉及文件**：[InternalPathBlockFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/InternalPathBlockFilter.java)
- **3. 新增网关统一 `ErrorWebExceptionHandler`**：
  - 新增 `GatewayErrorWebExceptionHandler`（`@Order(-2)` 优先于默认 `-1`），将路由未命中（404）、下游连接异常（502）、超时（504）、服务不可用（503）及未预期异常（500）统一输出为 `ApiResult` JSON。
  - **涉及文件**：[GatewayErrorWebExceptionHandler.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayErrorWebExceptionHandler.java)
- **4. 配置网关 `globalcors`**：
  - 在 `spring.cloud.gateway.server.webflux.globalcors` 下为 `/api/**` 启用白名单跨域配置（默认允许 `http://localhost:*` 与 `http://127.0.0.1:*`），使预检 `OPTIONS` 在网关层直接闭环响应。
  - **涉及文件**：[gateway-service/application.yaml](../../gateway-service/src/main/resources/application.yaml#L9-L29)
- **效果记录**：[i-05-gateway-error-and-cors.md](records/i-05-gateway-error-and-cors.md)

### I-06：支付后二次取消补偿键冲突丢失 & `booking_idempotency` 滞留 `PROCESSING`
- **状态**：已解决
- **1. 为 `RECONCILE_CANCEL_PENDING` 去重键引入 `booking.version`**：
  - `CompensationTaskType` 新增 `cancelPendingSourceEventId(bookingId, bookingVersion)`（格式 `RECONCILE_CANCEL_PENDING:{bookingId}:v{version}`），`BookingService.markCancelCompensatingAndEnqueue` 与 `BookingCompensationService.enqueueStaleBookings` 统一调用，实现“同轮严格去重、回退后二次取消不冲突”。
  - **涉及文件**：[CompensationTaskType.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/constant/CompensationTaskType.java#L24-L32)、[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L628-L631)、[BookingCompensationService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java#L184-L199)
- **2. 修复幂等记录 `PROCESSING` 滞留与终态回退**：
  - `BookingIdempotencyMapper.updateCompensatingByBookingId` 扩展为 `operation_status IN ('PROCESSING', 'COMPENSATING')`（命中 `idx_booking_idem_booking_status`）；
  - `BookingIdempotencyMapper.updateStatus` 增加 `operation_status IN ('PROCESSING', 'COMPENSATING')` 守卫，避免晚到的 `COMPENSATING` 写入覆盖已 `SUCCEEDED`/`FAILED` 的终态记录。
  - **涉及文件**：[BookingIdempotencyMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingIdempotencyMapper.java#L28-L68)
- **3. 统一 `result_code` 按 48 字符截断**：
  - `BookingService` 新增 `truncateResultCode`（上限 48，对齐 `VARCHAR(48)`）并应用于幂等状态写入点。
  - **涉及文件**：[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L514-L520)、[L616-L622](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L616-L622)、[L973-L979](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L973-L979)、[L1254-L1260](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L1254-L1260)
- **效果记录**：[i-06-booking-compensation-idempotency.md](records/i-06-booking-compensation-idempotency.md)

### I-07：最后管理员保护 MVCC 竞态 & 治理申诉 AB-BA 死锁
- **状态**：已解决
- **1. 消除最后管理员保护 InnoDB RR MVCC 竞态**：
  - `AdminUserService.updateUserStatus`（停用分支）与 `setPlatformAdminRole` 将 `roleService.lockActiveRole(PLATFORM_ADMIN)` 提前到事务内首条 SQL（早于 `loadRequiredAccount` 等普通 `SELECT`），避免提前固定旧 ReadView；
  - `UserRoleMapper.countOtherActiveAccountUsersWithActiveRole` 追加 `FOR SHARE` 强制当前读。
  - **涉及文件**：[AdminUserService.java](../../user-service/src/main/java/com/sportsvenue/user/admin/service/AdminUserService.java#L113-L133)、[L227-L237](../../user-service/src/main/java/com/sportsvenue/user/admin/service/AdminUserService.java#L227-L237)、[UserRoleMapper.java](../../user-service/src/main/java/com/sportsvenue/user/role/mapper/UserRoleMapper.java#L64-L82)
- **2. 统一治理申诉审批与直接恢复的加锁顺序**：
  - `MerchantMapper` 与 `VenueMapper` 新增 `selectByIdForUpdate`，`MerchantService.updateMerchantStatus` 与 `VenueService.restoreVenue` 改用 `selectByIdForUpdate` 当前读；
  - `GovernanceAppealService.reviewAppeal` 审批通过时改为先锁 `merchant`/`venue`，再锁 `governance_appeal` 并二次校验 `PENDING`，与直接恢复路径统一为严格 `merchant/venue -> governance_appeal` 锁顺序。
  - **涉及文件**：[MerchantMapper.java](../../venue-service/src/main/java/com/sportsvenue/venue/merchant/mapper/MerchantMapper.java#L10-L18)、[VenueMapper.java](../../venue-service/src/main/java/com/sportsvenue/venue/venue/mapper/VenueMapper.java#L13-L22)、[MerchantService.java](../../venue-service/src/main/java/com/sportsvenue/venue/merchant/service/MerchantService.java#L298)、[VenueService.java](../../venue-service/src/main/java/com/sportsvenue/venue/venue/service/VenueService.java#L416)、[GovernanceAppealService.java](../../venue-service/src/main/java/com/sportsvenue/venue/appeal/service/GovernanceAppealService.java#L301-L355)
- **效果记录**：[i-07-admin-mvcc-and-appeal-deadlock.md](records/i-07-admin-mvcc-and-appeal-deadlock.md)

### I-08：订单冲突分支泄露 SQL 异常、多实例单号取模碰撞与网关授权反查误判
- **状态**：已解决
- **1. 消除 4 处订单冲突兜底 SQL 异常泄露**：
  - `OrderService` 的 4 个重复键冲突兜底分支改为服务端 `log.warn` 记录底层原因，客户端统一返回安全业务提示文案。
  - **涉及文件**：[OrderService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L336-L338)、[L685-L687](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L685-L687)、[L896-L898](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L896-L898)、[L1039-L1041](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L1039-L1041)
- **2. 订单号与退款号嵌入完整雪花 ID 消除碰撞**：
  - `OrderService.buildOrderNo` 与 `RefundRecordService.buildRefundNo` 移除 `% 1_000_000`，改为直接拼接完整 `Long.toUnsignedString(id)`（36 字符 ≤ `VARCHAR(40)`），多实例碰撞概率归零。
  - **涉及文件**：[OrderService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L1318-L1320)、[RefundRecordService.java](../../order-service/src/main/java/com/sportsvenue/order/refund/service/RefundRecordService.java#L98-L100)
- **3. 收紧 `UserAuthorizationClient` 404 与空 2xx Fail-Closed 判定**：
  - 404 响应解析响应体并前置 `.switchIfEmpty(Mono.error(...))`，仅 `code == "USER_NOT_FOUND"` 返回 `Mono.empty()`（401），非业务 404 与空 2xx 均抛出异常触发网关 `503 AUTH_STATE_UNAVAILABLE`。
  - **涉及文件**：[UserAuthorizationClient.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/security/authz/UserAuthorizationClient.java#L35-L67)
- **效果记录**：[i-08-order-no-and-authz-client.md](records/i-08-order-no-and-authz-client.md)

### I-09：Inbox 间隙锁死锁、Consumer 启动失败不重连、迟到 `OrderPaid` 进 DLQ 与 Outbox 缺陷
- **状态**：已解决（零表结构变更）
- **1. Inbox 改用 Insert-First 消除 InnoDB Gap Lock 死锁**：
  - `MessageInboxMapper` 新增 `insertIgnoreProcessing`（`INSERT IGNORE`）与只读点查 `findProcessStatus`；
  - `MessageInboxService.claimInCurrentTransaction` 改为先 `INSERT IGNORE` 直接持行 X 锁（零 Gap Lock），仅在已存在（返回 `0`）时才 `findByKeyForUpdate`（命中已有行仅加 Record Lock）。
  - **涉及文件**：[MessageInboxMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/inbox/mapper/MessageInboxMapper.java#L29-L50)、[MessageInboxService.java](../../booking-service/src/main/java/com/sportsvenue/booking/inbox/service/MessageInboxService.java#L29-L66)
- **2. RocketMQ Consumer 升级 `SmartLifecycle` 并增加自动重连**：
  - `OrderEventRocketMqConsumer` 改为实现 `SmartLifecycle`（`Ordered.LOWEST_PRECEDENCE - 100` 晚启先停），启动失败清理半初始化实例并拉起守护线程按 `booking.rocketmq.reconnect-interval-ms`（默认 `10000ms`）定时重连直至恢复。
  - **涉及文件**：[OrderEventRocketMqConsumer.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/support/OrderEventRocketMqConsumer.java)、[BookingRocketMqProperties.java](../../booking-service/src/main/java/com/sportsvenue/booking/config/BookingRocketMqProperties.java)、[booking-service/application.yaml](../../booking-service/src/main/resources/application.yaml#L53-L55)
- **3. 发送按订单分区路由，消费端优雅收敛已退款迟到 `OrderPaid`**：
  - `OrderEventRocketMqProducer.send` 按 `aggregateId`（`orderId`）通过 `MessageQueueSelector` 路由至同一队列；
  - `BookingOrderEventService.handleOrderPaidInTx` 遇 `CANCELLED` 先本地检查 `ORDER_REFUNDED:{orderId}` 是否已 `DONE`，否则回滚并在事务外反查 `orderServiceClient.getOrderByBookingId`，核实订单权威状态为 `REFUNDED` 后开启短事务标记 `DONE` 跳过，避免进 DLQ。
  - **涉及文件**：[OrderEventRocketMqProducer.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/support/OrderEventRocketMqProducer.java#L66-L108)、[BookingOrderEventService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingOrderEventService.java#L180-L199)、[L347-L392](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingOrderEventService.java#L347-L392)
- **4. Outbox 事务后异步唤醒、多批 drain、超时租约计数与 Fencing**：
  - `MessageOutboxMapper.recoverStuckSending` 回收超时租约时先判 `attempt_count + 1 >= maxAttempts` 转 `DEAD`/`RETRY` 再递增 `attempt_count`；`markSent`/`markRetry`/`markDead` 增加 `AND next_attempt_at = #{expectedLeaseUntilUtc}` 租约 Fencing；
  - `OrderOutboxRelayService` 改为最多 `order.rocketmq.max-batches-per-run`（默认 20 批）drain 循环并校验 Fencing 更新行数，新增有界异步投递线程池供 `OrderOutboxService` 在 `afterCommit` 毫秒级唤醒。
  - **涉及文件**：[MessageOutboxMapper.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/mapper/MessageOutboxMapper.java#L45-L108)、[OrderOutboxRelayService.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/service/OrderOutboxRelayService.java)、[OrderOutboxService.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/service/OrderOutboxService.java#L140-L173)、[OrderRocketMqProperties.java](../../order-service/src/main/java/com/sportsvenue/order/config/OrderRocketMqProperties.java)、[order-service/application.yaml](../../order-service/src/main/resources/application.yaml#L45-L49)
- **效果记录**：[i-09-mq-inbox-outbox.md](records/i-09-mq-inbox-outbox.md)

### I-10：定时任务默认单线程阻塞、`DEAD` 任务队头饥饿与多实例重复抢占
- **状态**：已解决（零表结构变更）
- **1. 配置 4 线程独立调度线程池与优雅停机**：
  - `order-service` 与 `booking-service` 在 `application.yaml` 分别配置 `spring.task.scheduling.pool.size: 4`、独立线程前缀与 `await-termination: true`（`10s`），彻底隔离各 `@Scheduled` 任务避免互相饿死。
  - **涉及文件**：[order-service/application.yaml](../../order-service/src/main/resources/application.yaml#L14-L21)、[booking-service/application.yaml](../../booking-service/src/main/resources/application.yaml#L14-L21)
- **2. 消除 5 类 `findStale*` 的 `DEAD` 队头阻塞**：
  - `BookingMapper` 全部 5 个 `findStale*` 查询追加精准命中 `uk_booking_compensation_dedupe (task_type, booking_id, source_event_id)` 的 `AND NOT EXISTS (...)` 过滤（`findStaleCancelPending` 对齐版本化去重键），已有任务的旧预约直接跳过。
  - **涉及文件**：[BookingMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingMapper.java#L224-L343)
- **3. 三大定时扫描器统一采用 MySQL 8 `FOR UPDATE SKIP LOCKED` 与执行租约 Fencing**：
  - `BookingCompensationService` 新增短事务 `claimDueTasks`（`findDueTasksForUpdateSkipLocked` + `claimForExecution` 复用 `RETRYING` 状态并将 `next_attempt_at` 推迟到 `leaseUntilUtc`），事务外反查 `order-service`，5 处 `markRetry`/`markDead` 追加 `next_attempt_at = #{expectedLeaseUntilUtc}` Fencing；
  - `OrderTimeoutCloseService` 改为最多 `batchSize` 次独立短事务调用 `findNextExpiredPendingOrderForUpdateSkipLocked`（`LIMIT 1 FOR UPDATE SKIP LOCKED`）原子关单；
  - `OrderOutboxRelayService` 批捞改为短事务 `findDueEventsForUpdateSkipLocked` + 批量 `claimForSending`（省去每批 N 次 `selectById`），事务外投递。
  - **涉及文件**：[BookingCompensationProperties.java](../../booking-service/src/main/java/com/sportsvenue/booking/config/BookingCompensationProperties.java)、[BookingCompensationTaskMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingCompensationTaskMapper.java#L30-L114)、[BookingCompensationService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java#L99-L152)、[OrderMapper.java](../../order-service/src/main/java/com/sportsvenue/order/order/mapper/OrderMapper.java#L125-L141)、[OrderTimeoutCloseService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderTimeoutCloseService.java#L60-L111)、[MessageOutboxMapper.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/mapper/MessageOutboxMapper.java#L16-L31)、[OrderOutboxRelayService.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/service/OrderOutboxRelayService.java#L127-L169)
- **效果记录**：[i-10-scheduling-and-dead-starvation.md](records/i-10-scheduling-and-dead-starvation.md)

### I-11：长事务内执行同步远程 HTTP 与耗时 BCrypt 计算
- **状态**：已解决（零表结构变更）
- **1. 解耦商家审批事务与跨服务激活，消除状态分裂**：
  - `MerchantService.reviewApplication` 移除方法级 `@Transactional`，改用 `TransactionTemplate`：`APPROVE` 先在短事务内 `selectByIdForUpdate` 提交 `ACTIVE` 与审计并释放行锁，再在事务外幂等调用 `user-service` 激活成员与 `MERCHANT` 角色；遇确定性 404/409 按 `afterVersion` CAS 回退回 `PENDING`，遇超时/5xx 保留 `ACTIVE` 并支持管理员幂等重试收敛。
  - **涉及文件**：[MerchantService.java](../../venue-service/src/main/java/com/sportsvenue/venue/merchant/service/MerchantService.java#L198-L355)
- **2. 移出 `user-service` 事务内 BCrypt 与 Redis 操作**：
  - `AccountService.changeCurrentPhone` 与 `changeCurrentPassword` 移除 `@Transactional`（单条 CAS `UPDATE` 天然原子），直接尽力清理当前会话；
  - `RegistrationService.register` 改为事务外查询 `USER` 角色、计算 BCrypt 哈希、通过 `IdWorker.getId()` 预生成雪花 ID 并创建 Redis 会话，仅用极短 `TransactionTemplate` 原子插入 `user_account` + `user_role`，异常回滚时在事务外补偿删除 Redis 会话。
  - **涉及文件**：[AccountService.java](../../user-service/src/main/java/com/sportsvenue/user/account/service/AccountService.java#L110-L208)、[RegistrationService.java](../../user-service/src/main/java/com/sportsvenue/user/auth/service/RegistrationService.java#L65-L143)
- **3. 移出 `venue-service` 13 个商家写接口与 `booking-service` 2 处幂等回放的事务内只读 HTTP**：
  - `VenueService` 新增无事务 `resolveActiveMerchantId`，`VenueService`、`CourtService`、`ScheduleService`、`PriceRuleService`、`GovernanceAppealService` 全部 13 个商家写接口改为事务外解析 `merchantId` 与入参校验、短事务内纯本地 DB 读写；
  - `BookingService` 建单与取消的 `HoldStepResult` / `CancelEnterStepResult` 改为携带 `existingIdempotency`，退出 DB 事务与 Redis 锁后再调 `order-service` 执行幂等回放。
  - **涉及文件**：[VenueService.java](../../venue-service/src/main/java/com/sportsvenue/venue/venue/service/VenueService.java#L96-L290)、[CourtService.java](../../venue-service/src/main/java/com/sportsvenue/venue/court/service/CourtService.java#L104-L248)、[ScheduleService.java](../../venue-service/src/main/java/com/sportsvenue/venue/schedule/service/ScheduleService.java#L152-L360)、[PriceRuleService.java](../../venue-service/src/main/java/com/sportsvenue/venue/pricing/service/PriceRuleService.java#L210-L295)、[GovernanceAppealService.java](../../venue-service/src/main/java/com/sportsvenue/venue/appeal/service/GovernanceAppealService.java#L105-L216)、[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L204-L211)、[L314-L335](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L314-L335)、[L793-L804](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L793-L804)
- **效果记录**：[i-11-transaction-boundaries.md](records/i-11-transaction-boundaries.md)

### I-12：网关鉴权零缓存，全量请求穿透 `user-service` 与 MySQL
- **状态**：已解决（零表结构变更，含 JMeter 改前/改后实测对比与主动失效验证）
- **1. `user-service` 共享 Redis 授权快照管理与全写点主动失效**：
  - 新增 `AuthorizationSnapshotCacheService` 维护 `auth:user:{userId}`（TTL `300s ± 30s` 随机抖动），`putIfNewer` 使用单 Key Lua 原子比较 `tokenVersion` 防旧快照回填，`evictAfterCommit` 在事务提交后主动删除缓存；
  - `InternalAuthorizationService.getAuthorizationState` 查库后回填缓存；`AccountService`（换手机号、改密）、`AdminUserService`（启停账号、授/撤管理员）、`MembershipService`（激活商家成员）与 `PlatformAdminInitializer` 共 6 处授权变更点全部接入 `evictAfterCommit`。
  - **涉及文件**：[AuthorizationSnapshotCacheService.java](../../user-service/src/main/java/com/sportsvenue/user/security/authz/AuthorizationSnapshotCacheService.java)、[InternalAuthorizationService.java](../../user-service/src/main/java/com/sportsvenue/user/auth/service/InternalAuthorizationService.java#L41-L69)、[AccountService.java](../../user-service/src/main/java/com/sportsvenue/user/account/service/AccountService.java#L157-L214)、[AdminUserService.java](../../user-service/src/main/java/com/sportsvenue/user/admin/service/AdminUserService.java#L157-L276)、[MembershipService.java](../../user-service/src/main/java/com/sportsvenue/user/membership/service/MembershipService.java#L150-L154)、[PlatformAdminInitializer.java](../../user-service/src/main/java/com/sportsvenue/user/config/PlatformAdminInitializer.java#L118-L125)
- **2. `gateway-service` 响应式并发查缓存与版本防旧值穿透**：
  - 新增 `ReactiveAuthorizationCache` 读取 `auth:user:{userId}`（Redis 故障按 Fail-Closed 向上抛异常触发 503）；
  - `GatewayAuthenticationFilter.resolveAuthorization` 使用 `Mono.zip` 单 RTT 并发查会话与授权快照，命中且 `tokenVersion` 不大于缓存版本时直接放行/拦截（0 次 HTTP、0 次 MySQL）；当 JWT 的 `tokenVersion` 大于缓存版本时自动穿透回源刷新。
  - **涉及文件**：[ReactiveAuthorizationCache.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/security/authz/ReactiveAuthorizationCache.java)、[GatewayAuthenticationFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayAuthenticationFilter.java#L129-L157)
- **效果记录**：[i-12-gateway-auth-cache.md](records/i-12-gateway-auth-cache.md)（50 线程 20s 实测：TPS `1,186.61` → `1,775.83 req/s`（+49.7%），P99 `170ms` → `46ms`（-72.9%），错误率 `0.06%` → `0.00%`）

### I-13：场馆发现、详情与可约规则快照零缓存，查询冗余与日期缺粗粒度前置拦截
- **状态**：已解决（零表结构变更，含 JMeter 改前/改后实测对比与负缓存/越界日期验证）
- **1. 消除 `PublicVenueService` 重复查 `merchant` 与入口粗粒度日期前置拦截**：
  - `PublicVenueService.requireVisibleVenue` 复用已查出的 `merchantName` 传入 `VenueService.toVenueSummary(entity, merchantName)`；`getVenueBookingRules` 改为直接查 `venueService.getOrderedVenueSportTypes`，彻底省去重复查 `merchant`；
  - `AvailabilityService`（未来 29 天）与 `BookingService`（未来 6 天）在调用 `venueRulesClient` 前补齐不依赖时区的 `[utcToday - 1, utcToday + MAX_ADVANCE_DAYS + 1]` 粗粒度前置拦截，明显越界日期 O(1) 返回 400。
  - **涉及文件**：[PublicVenueService.java](../../venue-service/src/main/java/com/sportsvenue/venue/discovery/service/PublicVenueService.java#L170-L275)、[VenueService.java](../../venue-service/src/main/java/com/sportsvenue/venue/venue/service/VenueService.java#L555-L645)、[AvailabilityService.java](../../booking-service/src/main/java/com/sportsvenue/booking/availability/service/AvailabilityService.java#L68-L88)、[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L698-L710)
- **2. 基于版本号 Key 的共享 Redis 缓存与 `venue-service` 全写点主动失效**：
  - `venue-service` 引入 `spring-boot-starter-data-redis` 并新增 `VenueCacheSupport`，通过单场馆版本号 `venue:ver:{venueId}` 与列表版本号 `venue:list:ver` 实现 O(1) 逻辑失效（兼容 Redis Cluster，杜绝 `KEYS/SCAN`），缓存规则快照（`venue:rules:{id}:{ver}:{date}`）、详情（`venue:detail:{id}:{ver}`，均 300s±30s，404 负缓存 30s）与前 5 页列表（`venue:list:{listVer}:{sha256}`，60s±10s）；查库前取版本号回填，免疫旧值覆盖新版本；
  - `VenueService`（6 处写点 + 监听 `MerchantStatusChangedEvent` 批量失效商家名下场馆）、`CourtService`（3 处）、`ScheduleService`（3 处）、`PriceRuleService`（3 处）全部接入 `afterCommit` 递增版本号；
  - `booking-service` 新增 `VenueRulesCacheSupport` 并接入 `VenueRulesClient`，可约查询与下单报价优先只读命中共享 Redis 快照（0 HTTP、0 `venue_db` SQL），Redis 异常平滑降级直连 `venue-service`，`occupancy_slot` 始终实时查 MySQL。
  - **涉及文件**：[venue-service/pom.xml](../../venue-service/pom.xml)、[venue-service/application.yaml](../../venue-service/src/main/resources/application.yaml)、[VenueCacheSupport.java](../../venue-service/src/main/java/com/sportsvenue/venue/shared/support/VenueCacheSupport.java)、[MerchantStatusChangedEvent.java](../../venue-service/src/main/java/com/sportsvenue/venue/merchant/dto/MerchantStatusChangedEvent.java)、[MerchantService.java](../../venue-service/src/main/java/com/sportsvenue/venue/merchant/service/MerchantService.java#L418-L426)、[CourtService.java](../../venue-service/src/main/java/com/sportsvenue/venue/court/service/CourtService.java)、[ScheduleService.java](../../venue-service/src/main/java/com/sportsvenue/venue/schedule/service/ScheduleService.java)、[PriceRuleService.java](../../venue-service/src/main/java/com/sportsvenue/venue/pricing/service/PriceRuleService.java)、[VenueRulesCacheSupport.java](../../booking-service/src/main/java/com/sportsvenue/booking/shared/support/VenueRulesCacheSupport.java)、[VenueRulesClient.java](../../booking-service/src/main/java/com/sportsvenue/booking/shared/support/VenueRulesClient.java)
- **效果记录**：[i-13-venue-availability-cache.md](records/i-13-venue-availability-cache.md)（50 线程 20s 实测：总 TPS `628.89` → `1,389.92 req/s`（+121.0%，2.21×），总 Avg `73.76ms` → `33.35ms`（-54.8%），可约时间片 P99 `134ms` → `61ms`（-54.5%），全程 0 错误）

### I-14：热点抢单锁前穿透 `venue-service`/DB，放锁后缺已占片前置过滤
- **状态**：已解决（零表结构变更，含 JMeter 改前/改后热点抢单实测对比与零超卖/幂等/即时释放验证）
- **1. 新增 Redis 已占片短缓存（`booking:slot:occupied:{courtId}:{slotEpochSec}`）与主键只读快检**：
  - `OccupancySlotMapper` 新增聚簇主键只读联查 `findOccupiedSlotOwners` 与释放前点查 `findSlotStartsByBookingId`；
  - 新增 `OccupiedSlotCacheSupport`：Value 存占座人 `ownerUserId`，单次 `MGET` 区分非本人已占（0 SQL 直接返回 `409`）与本人已占（放行核查幂等表防误杀重试）；`markOccupiedAfterCommit` 在占片事务提交后、放锁前零空窗写入，`HELD` TTL 取 `min(30s, 距 hold_expires_at 剩余秒数)`、`CONFIRMED` 固定 `30s`；第 2 层 MySQL 主键快检命中后按需回填 `30s` 短缓存；Redis 异常静默降级 MySQL；
  - `BookingService`（1 处）、`BookingCompensationService`（3 处）与 `BookingOrderEventService`（4 处）全部 8 处占片释放路径统一接入 `afterCommit` 主动删除，取消或超时释放后毫秒级恢复可约。
  - **涉及文件**：[OccupiedSlotOwnerRow.java](../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/dto/OccupiedSlotOwnerRow.java)、[OccupiedSlotCacheSupport.java](../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/support/OccupiedSlotCacheSupport.java)、[OccupancySlotMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/mapper/OccupancySlotMapper.java#L100-L129)、[BookingCompensationService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java)、[BookingOrderEventService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingOrderEventService.java)
- **2. 重构 `BookingService.createBooking` 四层抢单防线与事务内写入顺序**：
  - 将粗粒度 UTC±1 日期边界校验提至入口最外层（0 I/O）；随后依次执行第 1 层 Redis 已占快检、第 2 层 MySQL 主键只读快检、第 3 层 `tryLockUser`/`tryLock`（前置于 `findIdempotencySafely` 与 `validateVenueAndQuote` 之前，挡住开抢第 0ms 首波并发与冷缓存击穿，幂等与冲突回放均移至放锁后执行）；
  - 第 4 层 `executeHoldInTransaction` 移除重复幂等查表，校验未支付上限后优先插入 `occupancy_slot` 主键（无物理外键），成功后再插入 `booking_idempotency`、`booking`、`booking_slot`。
  - **涉及文件**：[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L152-L258)、[L850-L954](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L850-L954)
- **效果记录**：[i-14-booking-hotspot.md](records/i-14-booking-hotspot.md)（50 线程 15s 实测：总 TPS `696.79` → `1,399.26 req/s`（+100.8%，2.01×），Avg `69.85ms` → `34.80ms`（-50.2%），P99 `302ms` → `107ms`（-64.6%），Max `3,697ms` → `1,190ms`，严格 1 笔 `200` 零超卖，0% 错误）

### I-15：缺少限流、可控连接池、网关超时与非核心调用隔离
- **状态**：已解决（零表结构变更、零新增外部依赖，已完成限流与跨服务链路实测）
- **1. 网关分级 Redis 令牌桶限流（兼容 Redis 3.0~7.x 与 Cluster）**：
  - 新增单 Key Lua 令牌桶脚本 `token_bucket_rate_limit.lua`（应用侧传入 `nowMs`）、`GatewayRateLimitProperties` 与 `GatewayRateLimitFilter`（`Order = -90`）：公开认证高开销写接口按 IP 限流（默认 `20 req/s`、突发 `40`），受保护交易写接口按可信 `X-User-Id` 限流（默认 `15 req/s`、突发 `30`），超限返回统一 `429 RATE_LIMITED` `ApiResult` JSON 与 `Retry-After` 头，Redis 故障按 Fail-Open 放行。
  - **涉及文件**：[token_bucket_rate_limit.lua](../../gateway-service/src/main/resources/redis/token_bucket_rate_limit.lua)、[GatewayRateLimitProperties.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/config/GatewayRateLimitProperties.java)、[GatewayRateLimitFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayRateLimitFilter.java)、[gateway-service/application.yaml](../../gateway-service/src/main/resources/application.yaml)
- **2. 网关代理超时与 Netty 连接池空闲驱逐**：
  - 为 `gateway-service` 代理 `httpclient` 配置 `connect-timeout: 2000`、`response-timeout: 10s`、`pool.max-connections: 256`、`max-idle-time: 30s`、`eviction-interval: 15s`；为 `userServiceWebClient` 配置独立 `ConnectionProvider`（`maxConnections=64`、`maxIdleTime=30s`、`evictInBackground=15s`）与 `CONNECT_TIMEOUT_MILLIS=2000`，早于 Tomcat 默认 60s 主动回收空闲连接避免 `PrematureCloseException`。
  - **涉及文件**：[gateway-service/application.yaml](../../gateway-service/src/main/resources/application.yaml#L12-L21)、[GatewaySecurityConfiguration.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/config/GatewaySecurityConfiguration.java#L41-L65)
- **3. 4 处内部 `RestClient` 升级连接池与 `UserProfileClient` 独立短超时/并发舱壁隔离**：
  - `booking-service`、`venue-service`、`order-service` 共 4 处 `RestClient` 由 `SimpleClientHttpRequestFactory` 升级为 JDK 21 原生 `JdkClientHttpRequestFactory`（`HTTP/1.1`、突破 5 连接上限、连接超时收敛为 `<= 2s`）；
  - `order-service` 为 `UserProfileClient` 拆分独立 `@Qualifier("userProfileRestClient")`（`1s` 连接 / `1.5s` 读超时）并接入 `Semaphore(16)` 快速失败舱壁降级（超限直接返回空映射，不占满订单主业务线程）。
  - **涉及文件**：[VenueServiceClientConfiguration.java](../../booking-service/src/main/java/com/sportsvenue/booking/config/VenueServiceClientConfiguration.java)、[OrderServiceClientConfiguration.java](../../booking-service/src/main/java/com/sportsvenue/booking/config/OrderServiceClientConfiguration.java)、[venue UserServiceClientConfiguration.java](../../venue-service/src/main/java/com/sportsvenue/venue/config/UserServiceClientConfiguration.java)、[order UserServiceClientConfiguration.java](../../order-service/src/main/java/com/sportsvenue/order/config/UserServiceClientConfiguration.java)、[UserServiceClientProperties.java](../../order-service/src/main/java/com/sportsvenue/order/config/UserServiceClientProperties.java)、[UserMembershipClient.java](../../order-service/src/main/java/com/sportsvenue/order/order/support/UserMembershipClient.java)、[UserProfileClient.java](../../order-service/src/main/java/com/sportsvenue/order/order/support/UserProfileClient.java)、[order-service/application.yaml](../../order-service/src/main/resources/application.yaml#L39-L44)
- **效果记录**：[i-15-resilience-and-rate-limit.md](records/i-15-resilience-and-rate-limit.md)

### I-16：基础配置缺默认 Redis 超时 & 多 Key Lua 不兼容 Redis Cluster
- **状态**：已解决（零表结构变更，已完成单 Key 刷新/退出与多片 Hash Tag 预约全链路实测）
- **1. 补齐默认 `spring.data.redis.timeout: 2s`**：
  - 在 `gateway-service`、`user-service`、`booking-service` 的基础 `application.yaml` 统一配置 `spring.data.redis.timeout: 2s`（全平台 4 个 Redis 服务齐平）。
  - **涉及文件**：[gateway/application.yaml](../../gateway-service/src/main/resources/application.yaml#L8-L10)、[user/application.yaml](../../user-service/src/main/resources/application.yaml#L14-L16)、[booking/application.yaml](../../booking-service/src/main/resources/application.yaml#L14-L16)
- **2. `booking-service` 多时间片 Key 增加 `{courtId}` Hash Tag**：
  - `SlotRedisLockSupport`（`booking:slot:lock:{courtId}:{slotEpochSec}`）与 `OccupiedSlotCacheSupport`（`booking:slot:occupied:{courtId}:{slotEpochSec}`）补齐 `{courtId}` Hash Tag，保证同场地连续 1~4 片的 Lua、`MGET`、批量 `DEL` 在 Redis Cluster 下同槽零 `CROSSSLOT`。
  - **涉及文件**：[SlotRedisLockSupport.java](../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/support/SlotRedisLockSupport.java#L112-L117)、[OccupiedSlotCacheSupport.java](../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/support/OccupiedSlotCacheSupport.java#L233-L236)
- **3. `user-service` 刷新轮换与退出登录收敛为单 Key 原子 CAS Lua**：
  - `revoke_current_session.lua` 改为单 Key（`auth:session:{sid}`）原子读旧 Hash 并删会话，Java 随后尽力清理 `auth:refresh:{hash}`；
  - `rotate_refresh_session.lua` 改为单 Key（`auth:session:{sid}`）原子 CAS 切换 `refreshTokenHash`；`RefreshSessionService.rotate` 先预写新索引 `auth:refresh:{newHash}` 再执行单 Key CAS，成功删旧索引、失败回滚删新索引，完全兼容 Redis Cluster 且不改会话键名。
  - **涉及文件**：[revoke_current_session.lua](../../user-service/src/main/resources/redis/revoke_current_session.lua)、[rotate_refresh_session.lua](../../user-service/src/main/resources/redis/rotate_refresh_session.lua)、[RefreshSessionService.java](../../user-service/src/main/java/com/sportsvenue/user/security/session/RefreshSessionService.java#L163-L300)
- **效果记录**：[i-16-redis-timeout-and-cluster.md](records/i-16-redis-timeout-and-cluster.md)

### I-17：历史表无过期清理 & 缺少 `X-Request-Id`/MDC 追踪与运行指标
- **状态**：已解决（零表结构变更、零新增外部依赖，已完成 `X-Request-Id`、MDC 日志与 Actuator/Micrometer 指标全链路实测）
- **1. 全链路 `X-Request-Id` / MDC 追踪与审计 `trace_id` 填充（`ApiResult` 保持不含 `traceId`）**：
  - `common.web` 新增 `RequestIdContext`（正则白名单 64 字符清洗/生成 32 位 UUID）、`RequestIdServletFilter`（MDC 注入与回写响应头）与 `RequestIdClientHttpRequestInterceptor`，通过 `CommonWebAutoConfiguration` 自动装配至全部 Servlet 服务与 `RestClient.Builder`；
  - `gateway-service` 新增 `GatewayRequestIdFilter`（`beforeCommit` 保证严格单份响应头）并在 `GatewayAuthenticationFilter`/`UserAuthorizationClient` 向 `user-service` 透传；
  - `AdminAuditService`、`VenueAuditService` 改为填充 `RequestIdContext.currentRequestId()`；全 5 个服务 `application.yaml` 配置 `logging.pattern.level: "%5p [req=%X{requestId:-}]"`。
  - **涉及文件**：[RequestIdContext.java](../../common/src/main/java/com/sportsvenue/common/web/RequestIdContext.java)、[RequestIdServletFilter.java](../../common/src/main/java/com/sportsvenue/common/web/RequestIdServletFilter.java)、[RequestIdClientHttpRequestInterceptor.java](../../common/src/main/java/com/sportsvenue/common/web/RequestIdClientHttpRequestInterceptor.java)、[CommonWebAutoConfiguration.java](../../common/src/main/java/com/sportsvenue/common/web/CommonWebAutoConfiguration.java)、[GatewayRequestIdFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayRequestIdFilter.java)、[GatewayAuthenticationFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayAuthenticationFilter.java)、[UserAuthorizationClient.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/security/authz/UserAuthorizationClient.java)、[AdminAuditService.java](../../user-service/src/main/java/com/sportsvenue/user/audit/service/AdminAuditService.java)、[VenueAuditService.java](../../venue-service/src/main/java/com/sportsvenue/venue/audit/service/VenueAuditService.java)
- **2. 历史幂等表与消息表定时小批量清理**：
  - `booking-service` 新增 `BookingCleanupProperties` 与 `BookingHistoryCleanupService`（每小时分批清理过期终态 `booking_idempotency` 与 30 天前 `DONE` `message_inbox`，严禁删除进行中/待补偿/重试记录）；
  - `order-service` 新增 `OrderCleanupProperties` 与 `OrderHistoryCleanupService`（每小时分批清理过期终态 `order_idempotency` 与 14 天前 `SENT` `message_outbox`，严禁删除进行中与 `DEAD` 死信记录）。
  - **涉及文件**：[BookingIdempotencyMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingIdempotencyMapper.java)、[MessageInboxMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/inbox/mapper/MessageInboxMapper.java)、[BookingCleanupProperties.java](../../booking-service/src/main/java/com/sportsvenue/booking/config/BookingCleanupProperties.java)、[BookingHistoryCleanupService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingHistoryCleanupService.java)、[OrderIdempotencyMapper.java](../../order-service/src/main/java/com/sportsvenue/order/order/mapper/OrderIdempotencyMapper.java)、[MessageOutboxMapper.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/mapper/MessageOutboxMapper.java)、[OrderCleanupProperties.java](../../order-service/src/main/java/com/sportsvenue/order/config/OrderCleanupProperties.java)、[OrderHistoryCleanupService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderHistoryCleanupService.java)
- **3. Actuator 指标暴露与业务积压/限流 Micrometer 指标**：
  - `ServiceSecurityAutoConfiguration` 放行内部 `GET /actuator/metrics/**`，全 5 服务配置暴露 `health,info,metrics`；
  - 新增 `BookingMetricsCollector`（`sportsvenue.booking.compensation.backlog`、`sportsvenue.booking.inbox.backlog`）、`OrderMetricsCollector`（`sportsvenue.order.outbox.backlog`），后台每 30 秒聚合刷新（抓取零 SQL），并在 `GatewayRateLimitFilter` 接入 `sportsvenue.gateway.rate_limit.rejected` Counter。
  - **涉及文件**：[ServiceSecurityAutoConfiguration.java](../../common/src/main/java/com/sportsvenue/common/auth/config/ServiceSecurityAutoConfiguration.java)、[BookingCompensationTaskMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingCompensationTaskMapper.java)、[BookingMetricsCollector.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/support/BookingMetricsCollector.java)、[OrderMetricsCollector.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/support/OrderMetricsCollector.java)、[GatewayRateLimitFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayRateLimitFilter.java) 及 5 服务 `application.yaml`
- **效果记录**：[i-17-cleanup-tracing-and-metrics.md](records/i-17-cleanup-tracing-and-metrics.md)

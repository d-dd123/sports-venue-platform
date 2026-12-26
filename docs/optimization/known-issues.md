# 后端已知问题清单

> **覆盖范围**：`common`、`gateway-service`、`user-service`、`venue-service`、`booking-service`、`order-service` 及 4 套数据库 DDL（不含测试）。  
> **说明**：本文档经逐行源码核查与校准，已剔除当前不可达或无实际收益的防御性条目，并按推荐落地顺序重新编号（`I-01` ~ `I-17`），与 [roadmap.md](roadmap.md) 一一对应。

---

## 问题总览

| 编号 | 归属模块 | 触发级别 | 状态 | 问题摘要 |
| :--- | :--- | :---: | :---: | :--- |
| **I-01** | 全部 4 个业务库 | 直接触发 | 已解决（见 [i-01](records/i-01-db-indexes.md)） | 缺少核心二级索引，写路径触发 InnoDB 全表 Next-Key 锁，高频查询全表扫描与前导 `%` 模糊查 |
| **I-02** | `booking-service` | 直接触发 | 已解决（见 [i-02](records/i-02-booking-order-consistency.md)） | `OrderServiceClient` 4xx/404 误判为确定性拒绝/不存在；建单与退款回调缺 CAS 影响行数校验；15 秒宽限期慢请求竞态 |
| **I-03** | `booking`、`order-service` | 直接触发 | 已解决（见 [i-03](records/i-03-bigdecimal-dos.md)） | `BigDecimal` 先 `setScale(2)` 后校验上限，存在科学计数法 CPU/OOM DoS 漏洞 |
| **I-04** | `common`、`order`、`booking-service` | 直接触发 | 已解决（见 [i-04](records/i-04-exception-handler.md)） | 全局异常处理器吞掉 `@PreAuthorize` 权限异常与标准 MVC 4xx 返回 HTTP 500，且 500 仅打异常类名缺排障日志 |
| **I-05** | `gateway-service` | 直接触发 | 已解决（见 [i-05](records/i-05-gateway-error-and-cors.md)） | 鉴权过滤器错误捕获覆盖下游转发链；`/internal/**` 封堵为死代码；缺少统一错误处理器与 `globalcors` |
| **I-06** | `booking-service` | 直接触发 | 已解决（见 [i-06](records/i-06-booking-compensation-idempotency.md)） | 支付后二次取消补偿去重键冲突导致补偿丢失；`booking_idempotency` 存在 `PROCESSING` 滞留 |
| **I-07** | `user`、`venue-service` | 直接触发 | 已解决（见 [i-07](records/i-07-admin-mvcc-and-appeal-deadlock.md)） | 最后管理员保护存在 InnoDB RR MVCC 竞态；治理申诉审批与直接恢复存在 AB-BA 死锁 |
| **I-08** | `order`、`gateway-service` | 条件触发 | 已解决（见 [i-08](records/i-08-order-no-and-authz-client.md)） | 订单冲突分支直出底层 SQL 异常；多实例单号取模存在同秒碰撞；网关授权反查将非业务 404/空体误判为 401 |
| **I-09** | `order`、`booking-service` | 直接触发 | 已解决（见 [i-09](records/i-09-mq-inbox-outbox.md)） | Inbox 先查后插触发间隙锁死锁；RocketMQ Consumer 启动失败永不重连；迟到 `OrderPaid` 进 DLQ；Outbox 轮询慢与租约缺陷 |
| **I-10** | `order`、`booking-service` | 直接触发 | 已解决（见 [i-10](records/i-10-scheduling-and-dead-starvation.md)） | 定时任务共用默认单线程池互饿；`reconcileStaleBookings` 存在 20 条 `DEAD` 队头阻塞；多实例缺防重 |
| **I-11** | 4 个业务服务 | 直接触发 | 已解决（见 [i-11](records/i-11-transaction-boundaries.md)） | 商家审批事务内同步 HTTP 存在跨服务状态分裂；注册/改密/换手机号及 13 个商家写接口在事务内执行 BCrypt/HTTP/Redis |
| **I-12** | `gateway`、`user-service` | 直接触发 | 已解决（见 [i-12](records/i-12-gateway-auth-cache.md)） | 网关鉴权零缓存，全量请求串行穿透 `user-service` 与 2 次 MySQL 查询 |
| **I-13** | `venue`、`booking-service` | 直接触发 | 已解决（见 [i-13](records/i-13-venue-availability-cache.md)） | 场馆发现、详情与可约规则快照零缓存（单次可约触发 8~9 次 SQL 且重复查 `merchant`），日期缺粗粒度前置拦截 |
| **I-14** | `booking-service` | 直接触发 | 已解决（见 [i-14](records/i-14-booking-hotspot.md)） | 热点抢单进锁前穿透 `booking_idempotency` 与 `venue-service`，放锁后缺已占片前置过滤导致反复开写事务回滚 |
| **I-15** | `gateway` + 3 个业务服务 | 直接触发 | 已解决（见 [i-15](records/i-15-resilience-and-rate-limit.md)） | 网关无限流、缺代理超时与 Netty 空闲驱逐；内部 `RestClient` 无可控连接池，非核心昵称查询缺超时/隔离 |
| **I-16** | `gateway`、`user`、`booking-service` | 条件触发 | 已解决（见 [i-16](records/i-16-redis-timeout-and-cluster.md)） | 基础 `application.yaml` 缺默认 Redis 超时；多 Key Lua 脚本不兼容 Redis Cluster |
| **I-17** | 全模块 | 直接触发 | 已解决（见 [i-17](records/i-17-cleanup-tracing-and-metrics.md)） | 幂等表与消息表无过期清理持续膨胀；缺少 `X-Request-Id`/MDC 追踪与基础运行/积压指标 |

---

## 问题明细

### I-01：数据库缺少二级索引、绕过已有索引与前导通配符查询
- **位置**：[booking-service.sql](../../database/booking-service.sql)、[order-service.sql](../../database/order-service.sql)、[venue-service.sql](../../database/venue-service.sql)、[user-service.sql](../../database/user-service.sql)、[OccupancySlotMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/mapper/OccupancySlotMapper.java#L44-L103)、[BookingIdempotencyMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingIdempotencyMapper.java#L45-L59)、[MessageOutboxMapper.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/mapper/MessageOutboxMapper.java#L16-L52)、[BookingMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingMapper.java#L16-L22)、[PaymentRecordMapper.java](../../order-service/src/main/java/com/sportsvenue/order/payment/mapper/PaymentRecordMapper.java#L36-L44)、[RefundRecordMapper.java](../../order-service/src/main/java/com/sportsvenue/order/refund/mapper/RefundRecordMapper.java#L40-L50)、[VenueMapper.java](../../venue-service/src/main/java/com/sportsvenue/venue/venue/mapper/VenueMapper.java#L13-L45)、[OrderService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L478-L488)、[PriceRuleService.java](../../venue-service/src/main/java/com/sportsvenue/venue/pricing/service/PriceRuleService.java#L123-L170)
- **现象**：
  1. （已解决）`occupancy_slot`、`booking_idempotency`、`message_outbox` 无写条件索引，在 `REPEATABLE READ` 下触发 InnoDB 全表 Next-Key 排他锁。
  2. （已解决）`BookingMapper.countActiveUnpaidByUserId`、`PaymentRecordMapper.findSucceededByOrderId`、`RefundRecordMapper.findSucceededByOrderId` 未引用已有的唯一守卫列，绕过唯一索引。
  3. （已解决）`orders`、`booking`、`booking_compensation_task`、`venue`、`merchant`、`user_account`、`user_role` 的定时扫表与分页接口缺少二级索引。
  4. （已解决）`orderNo`、`city`、`district`、`phone` 筛选使用前导 `%` 模糊查；`listPriceRulesForBookingDate` 全量捞出历史价格规则在内存过滤；分页接口未限制最大页码。

### I-02：建单/退款回调状态机缺口、`OrderServiceClient` 4xx 误判与宽限期慢请求竞态
- **位置**：[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L498-L590)、[L912-L1038](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L912-L1038)、[OrderServiceClient.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/support/OrderServiceClient.java#L73-L210)、[BookingCompensationService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java#L389-L428)、[L673-L709](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java#L673-L709)
- **现象**：
  1. （已解决）`OrderServiceClient` 将 `408`/`429`/非业务 `404`/无业务 `code` 的 4xx 归为 `Rejected`，且 `getOrderByBookingId` 不校验响应体 `code == "ORDER_NOT_FOUND"` 直接当 `NotFound`，可能误触发占片释放或退款回退。
  2. （已解决）`CreateOrderOutcome.Succeeded` 与 `RefundOrderOutcome.Rejected` 未校验状态更新影响行数（慢请求叠加补偿判失败后可能返回 `PENDING_PAYMENT` 幽灵单）；`CreateOrderOutcome.Rejected` 存在先删 `occupancy_slot` 再 `markCreateFailed` 且不检返回值的状态机防御性缺口。
  3. （已解决）建单与退款补偿共用 15 秒宽限期（下限 5 秒），在途慢请求超过宽限期易被提前释放或回退。

### I-03：`BigDecimal` 科学计数法 CPU/OOM DoS
- **位置**：[OrderService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L1169-L1181)、[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L1208-L1220)、[CreateBookingRequest.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/dto/CreateBookingRequest.java#L27-L30)、[PayOrderRequest.java](../../order-service/src/main/java/com/sportsvenue/order/order/dto/PayOrderRequest.java#L12-L16)
- **现象**：（已解决）`normalizeMoney` 原先执行 `raw.setScale(2, RoundingMode.UNNECESSARY)` 再校验 `MAX_AMOUNT`，且 DTO 缺少 `@DecimalMax`。Jackson 允许直接反序列化短文本大指数数值（如 `1e5000000`），`stripTrailingZeros().scale()` 为负数可绕过小数位校验，随后 `setScale(2)` 触发巨型 `BigInteger` 分配（JDK 21 实测仅 `1e500000` 即耗 CPU 165ms+），且支付接口在查库前即可直接触发。

### I-04：全局异常处理器吞掉权限与标准 MVC 4xx 异常，且 500 缺少排障日志
- **位置**：[ApiExceptionHandler.java](../../common/src/main/java/com/sportsvenue/common/web/ApiExceptionHandler.java#L30-L202)、[SecurityApiExceptionHandler.java](../../common/src/main/java/com/sportsvenue/common/auth/support/SecurityApiExceptionHandler.java)、[ServiceSecurityAutoConfiguration.java](../../common/src/main/java/com/sportsvenue/common/auth/config/ServiceSecurityAutoConfiguration.java#L65-L69)
- **现象**：
  1. （已解决）`@ExceptionHandler(Exception.class)` 原在 `DispatcherServlet` 内直接拦截并转为 HTTP 500：`@PreAuthorize` 抛出的 `AuthorizationDeniedException`（因 `/api/merchant/**` 未在 URL 层设角色拦截，普通用户访问直接返 500 而非 403）、`MissingServletRequestParameterException`、`NoResourceFoundException`、`HttpRequestMethodNotSupportedException` 及 `HttpMediaTypeNotSupportedException`（同时已补齐 `HandlerMethodValidationException`）。
  2. （已解决）兜底 500 分支原仅输出 `exception.getClass().getSimpleName()`，未打印堆栈与请求路径，线上出现未预期 500 无法定位根因。

### I-05：网关错误边界覆盖下游转发链、`/internal/**` 封堵失效，缺统一错误处理器与 CORS
- **位置**：[GatewayAuthenticationFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayAuthenticationFilter.java#L106-L176)、[InternalPathBlockFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/InternalPathBlockFilter.java)、[GatewayErrorWebExceptionHandler.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayErrorWebExceptionHandler.java)、[gateway-service/application.yaml](../../gateway-service/src/main/resources/application.yaml#L9-L48)
- **现象**：
  1. （已解决）`GatewayAuthenticationFilter` 的 `.onErrorResume(...)` 原包裹了含 `chain.filter(...)` 在内的整个响应式链，受保护接口遇到下游连接拒绝、断连或代理超时时均被误报为 `503 AUTH_STATE_UNAVAILABLE`。
  2. （已解决）`InternalPathBlockFilter` 原实现 `GlobalFilter`（仅路由命中后触发），因路由表不含 `/internal/**` 而沦为死代码，外部请求落入 Spring Boot 默认 404 JSON。
  3. （已解决）网关原无自定义 `ErrorWebExceptionHandler`，路由未命中或下游连接故障均返回非 `ApiResult` 默认错误体。
  4. （已解决）网关原无 `globalcors`，独立域前端触发跨域 `OPTIONS` 预检会被拒绝无法完成预检。

### I-06：支付后二次取消补偿键冲突丢失 & `booking_idempotency` 滞留 `PROCESSING`
- **位置**：[CompensationTaskType.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/constant/CompensationTaskType.java#L24-L32)、[BookingIdempotencyMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingIdempotencyMapper.java#L28-L68)、[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L607-L643)、[BookingCompensationService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java#L184-L199)
- **现象**：
  1. （已解决）`RECONCILE_CANCEL_PENDING` 的 `source_event_id` 原固定为 `RECONCILE_CANCEL_PENDING:{bookingId}`，首次取消失败回退 `CONFIRMED` 后任务仅标 `DONE` 不删行，用户发起二次取消时 `insertIgnore` 被唯一索引静默忽略，再遇退款超时或 MQ 丢失将永久卡死 `CANCEL_PENDING`。
  2. （已解决）`updateCompensatingByBookingId` 原仅匹配 `COMPENSATING` 不覆盖 `PROCESSING`，且 `updateStatus` 缺终态保护；在慢请求冲突或清理失败时导致幂等记录滞留 `PROCESSING`，或在快速事件到达时被晚到写入回退为 `COMPENSATING`。
  3. （已解决）`booking_idempotency.result_code` 列宽 `VARCHAR(48)`，写点已统一按 48 截断。

### I-07：最后管理员保护 MVCC 竞态 & 治理申诉 AB-BA 死锁
- **位置**：[AdminUserService.java](../../user-service/src/main/java/com/sportsvenue/user/admin/service/AdminUserService.java#L113-L133)、[L227-L237](../../user-service/src/main/java/com/sportsvenue/user/admin/service/AdminUserService.java#L227-L237)、[UserRoleMapper.java](../../user-service/src/main/java/com/sportsvenue/user/role/mapper/UserRoleMapper.java#L64-L82)、[GovernanceAppealService.java](../../venue-service/src/main/java/com/sportsvenue/venue/appeal/service/GovernanceAppealService.java#L301-L355)、[MerchantService.java](../../venue-service/src/main/java/com/sportsvenue/venue/merchant/service/MerchantService.java#L298)、[VenueService.java](../../venue-service/src/main/java/com/sportsvenue/venue/venue/service/VenueService.java#L416)
- **现象**：
  1. （已解决）`updateUserStatus` 与 `setPlatformAdminRole` 原在 InnoDB `REPEATABLE READ` 下先执行普通 `SELECT` 固定 ReadView，再 `lockActiveRole`，且计数为无锁快照读，双管理员并发互停或互撤权限可将活跃管理员清零。
  2. （已解决）`reviewAppeal` 原按 `governance_appeal -> merchant/venue` 加锁，而直接恢复经同步同事务 `@EventListener` 按相反顺序加锁，并发操作同一目标会触发 AB-BA 死锁（Error 1213）。

### I-08：订单冲突分支泄露 SQL 异常、多实例单号取模碰撞与网关授权反查误判
- **位置**：[OrderService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L336-L338)、[L685-L687](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L685-L687)、[L896-L898](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L896-L898)、[L1039-L1041](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L1039-L1041)、[L1318-L1320](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L1318-L1320)、[RefundRecordService.java](../../order-service/src/main/java/com/sportsvenue/order/refund/service/RefundRecordService.java#L98-L100)、[UserAuthorizationClient.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/security/authz/UserAuthorizationClient.java#L35-L67)
- **现象**：
  1. （已解决）`OrderService` 4 处冲突兜底分支原将 `originalException.getMostSpecificCause().getMessage()` 拼入 `OrderConflictException` 并原样返回客户端，暴露底层表名与索引名。
  2. （已解决）`buildOrderNo` / `buildRefundNo` 原对雪花 ID 取模 `1_000_000`，多实例部署下同秒存在唯一索引碰撞风险。
  3. （已解决）`UserAuthorizationClient` 原遇任意非业务 `404` 或空 2xx 响应体均返回 `Mono.empty()`，被网关误判为 `401 AUTH_SESSION_STALE` 强制登出而非 503 Fail-Closed。

### I-09：Inbox 间隙锁死锁、Consumer 启动失败不重连、迟到 `OrderPaid` 进 DLQ 与 Outbox 缺陷
- **位置**：[MessageInboxService.java](../../booking-service/src/main/java/com/sportsvenue/booking/inbox/service/MessageInboxService.java#L29-L66)、[MessageInboxMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/inbox/mapper/MessageInboxMapper.java#L29-L50)、[OrderEventRocketMqConsumer.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/support/OrderEventRocketMqConsumer.java)、[BookingOrderEventService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingOrderEventService.java#L180-L199)、[L347-L392](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingOrderEventService.java#L347-L392)、[OrderEventRocketMqProducer.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/support/OrderEventRocketMqProducer.java#L66-L108)、[OrderOutboxRelayService.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/service/OrderOutboxRelayService.java)、[OrderOutboxService.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/service/OrderOutboxService.java#L140-L173)、[MessageOutboxMapper.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/mapper/MessageOutboxMapper.java#L45-L108)
- **现象**：
  1. （已解决）`MessageInboxService` 原先 `SELECT FOR UPDATE` 再 `INSERT`：在 InnoDB RR 下不仅同 `eventId` 重复消费会死锁，2~8 个消费线程正常并发消费不同订单的递增 `ORDER_PAID:{snowflakeId}` 时，也会命中主键尾部同一间隙触发 Gap Lock 死锁（Error 1213）。
  2. （已解决）`OrderEventRocketMqConsumer` 原在 `@PostConstruct` 启动且 `catch` 吞掉异常无任何重连逻辑，RocketMQ 晚启或瞬断即导致永久停止消费且健康检查仍为 UP；未使用 `SmartLifecycle` 控制启停顺序。
  3. （已解决）发送端原无分区保序且 `handleOrderPaidInTx` 将已退款终态 `CANCELLED` 归入 `CLOSED_BOOKING_STATUSES` 重试：当补偿抢先置 `CONFIRMED` 且退款推进为 `CANCELLED` 后，迟到 `OrderPaid` 到达会循环重试 16 次进入 DLQ。
  4. （已解决）Outbox 原仅靠 2s 轮询（50 条/批无 drain，必有 0~2s 延迟且单实例吞吐上限 ≤25 条/s）；`recoverStuckSending` 不递增 `attempt_count`（毒丸崩溃或写库异常会无限循环）；多实例下 `markSent`/`markRetry`/`markDead` 缺少租约 Fencing。

### I-10：定时任务默认单线程阻塞、`DEAD` 任务队头饥饿与多实例重复抢占
- **位置**：[order-service/application.yaml](../../order-service/src/main/resources/application.yaml#L14-L21)、[booking-service/application.yaml](../../booking-service/src/main/resources/application.yaml#L14-L21)、[OrderTimeoutCloseService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderTimeoutCloseService.java#L60-L111)、[OrderMapper.java](../../order-service/src/main/java/com/sportsvenue/order/order/mapper/OrderMapper.java#L125-L141)、[OrderOutboxRelayService.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/service/OrderOutboxRelayService.java#L127-L169)、[MessageOutboxMapper.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/mapper/MessageOutboxMapper.java#L16-L31)、[BookingCompensationService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java#L99-L152)、[BookingCompensationTaskMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingCompensationTaskMapper.java#L30-L114)、[BookingMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingMapper.java#L224-L343)
- **现象**：
  1. （已解决）`order-service` 与 `booking-service` 原均未配置调度线程池（Spring Boot 默认 1 线程），单任务遇 MQ 或 HTTP 超时可阻塞同服务另一核心定时任务 100~150s 以上。
  2. （已解决）`reconcileStaleBookings` 的 5 个 `findStale*` 查询原按时间升序 `LIMIT 20` 且未排除已有 `DEAD` 任务的预约，叠加 `insertIgnore`：一旦某中间态累计 20 条未清理 `DEAD` 预约，后续异常预约将永久无法被扫到，且 `ORDER_PENDING`/`PENDING_PAYMENT` 对应用户的 `active_unpaid_user_guard` 将被永久卡死。
  3. （已解决）定时扫描原无 `SKIP LOCKED` 或执行租约防重，其中 `BookingCompensationService` 无占领态，多实例会 N 倍并发重复反查 `order-service`。

### I-11：长事务内执行同步远程 HTTP 与耗时 BCrypt 计算
- **位置**：[MerchantService.java](../../venue-service/src/main/java/com/sportsvenue/venue/merchant/service/MerchantService.java#L198-L355)、[AccountService.java](../../user-service/src/main/java/com/sportsvenue/user/account/service/AccountService.java#L110-L208)、[RegistrationService.java](../../user-service/src/main/java/com/sportsvenue/user/auth/service/RegistrationService.java#L65-L143)、[VenueService.java](../../venue-service/src/main/java/com/sportsvenue/venue/venue/service/VenueService.java#L96-L290)、[CourtService.java](../../venue-service/src/main/java/com/sportsvenue/venue/court/service/CourtService.java#L104-L248)、[ScheduleService.java](../../venue-service/src/main/java/com/sportsvenue/venue/schedule/service/ScheduleService.java#L152-L360)、[PriceRuleService.java](../../venue-service/src/main/java/com/sportsvenue/venue/pricing/service/PriceRuleService.java#L210-L295)、[GovernanceAppealService.java](../../venue-service/src/main/java/com/sportsvenue/venue/appeal/service/GovernanceAppealService.java#L105-L216)、[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L204-L211)、[L314-L335](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L314-L335)、[L793-L804](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L793-L804)
- **现象**：
  1. （已解决）**跨服务状态分裂**：`MerchantService.reviewApplication` 原在 `@Transactional`（持 `merchant` 行锁）内同步调 `user-service` 激活成员与 `MERCHANT` 角色，若远端已提交但读超时/断网触发本地回滚，将造成跨服务状态分裂（后续若管理员改点驳回将永久不一致）。
  2. （已解决）**事务内 BCrypt/Redis 占连接**：`AccountService.changeCurrentPhone` / `changeCurrentPassword` 仅执行单条 CAS `UPDATE` 原加了 `@Transactional`，导致 1~2 次 BCrypt cost 10（~120-240ms）占用 DB 连接；`RegistrationService.register` 原在事务内执行 BCrypt 与 2 次 Redis `SET`。
  3. （已解决）**事务内只读 HTTP 占连接**：`VenueService`、`CourtService`、`ScheduleService`、`PriceRuleService`、`GovernanceAppealService` 共 13 个商家写接口原均在 `@Transactional` 首行同步 HTTP 查询 `merchantId`；另 `BookingService` 建单（且套在 Redis 锁内）与取消在同幂等键并发竞态时原也在事务内同步 HTTP 反查订单。

### I-12：网关鉴权零缓存，全量请求穿透 `user-service` 与 MySQL
- **位置**：[GatewayAuthenticationFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayAuthenticationFilter.java#L129-L157)、[ReactiveAuthorizationCache.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/security/authz/ReactiveAuthorizationCache.java)、[AuthorizationSnapshotCacheService.java](../../user-service/src/main/java/com/sportsvenue/user/security/authz/AuthorizationSnapshotCacheService.java)、[InternalAuthorizationService.java](../../user-service/src/main/java/com/sportsvenue/user/auth/service/InternalAuthorizationService.java#L41-L69)、[AccountService.java](../../user-service/src/main/java/com/sportsvenue/user/account/service/AccountService.java#L157-L214)、[AdminUserService.java](../../user-service/src/main/java/com/sportsvenue/user/admin/service/AdminUserService.java#L157-L276)、[MembershipService.java](../../user-service/src/main/java/com/sportsvenue/user/membership/service/MembershipService.java#L150-L154)、[PlatformAdminInitializer.java](../../user-service/src/main/java/com/sportsvenue/user/config/PlatformAdminInitializer.java#L118-L125)
- **现象**：（已解决）除 5 个公开路由与 `OPTIONS` 外，全站几乎所有 API 请求原均串行执行 1 次 Redis 会话检查 + 1 次跨服务 HTTP 调 `user-service` + 2 次 `user_db` 查询，`user-service` 及其数据库成为全平台吞吐上限与单点依赖。现已引入共享 Redis 授权快照缓存（`auth:user:{userId}`）与 `user-service` 全部 6 处授权变更点 `afterCommit` 主动失效，兼顾高吞吐与停用/改密/撤权实时生效。

### I-13：场馆发现、详情与可约规则快照零缓存，查询冗余与日期缺粗粒度前置拦截
- **位置**：[VenueCacheSupport.java](../../venue-service/src/main/java/com/sportsvenue/venue/shared/support/VenueCacheSupport.java)、[PublicVenueService.java](../../venue-service/src/main/java/com/sportsvenue/venue/discovery/service/PublicVenueService.java#L83-L250)、[VenueService.java](../../venue-service/src/main/java/com/sportsvenue/venue/venue/service/VenueService.java#L540-L655)、[VenueRulesCacheSupport.java](../../booking-service/src/main/java/com/sportsvenue/booking/shared/support/VenueRulesCacheSupport.java)、[VenueRulesClient.java](../../booking-service/src/main/java/com/sportsvenue/booking/shared/support/VenueRulesClient.java#L41-L72)、[AvailabilityService.java](../../booking-service/src/main/java/com/sportsvenue/booking/availability/service/AvailabilityService.java#L68-L88)、[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L698-L710)
- **现象**：
  1. （已解决）场馆列表（4 次 SQL）、详情（8 次 SQL）与可约时间片规则快照原均零缓存：单次可约查询触发 1 次同步 HTTP + `venue_db` 7~8 次 SQL（其中 `toVenueSummary` 重复查询了 `merchant` 表）+ `booking_db` 1 次 SQL。现已消除重复查 `merchant`，并引入基于版本号 Key（`venue:ver:{venueId}`、`venue:list:ver`）的共享 Redis 缓存与全写点 `afterCommit` 主动失效，`occupancy_slot` 仍保持实时查库。
  2. （已解决）日期校验原在远程调用 `venue-service` 之后，缺少不依赖时区的粗粒度边界前置拦截 `[utcToday - 1, utcToday + MAX_ADVANCE_DAYS + 1]`，现已在 `AvailabilityService` 与 `BookingService` 入口补齐 O(1) 前置拦截。

### I-14：热点抢单锁前穿透 `venue-service`/DB，放锁后缺已占片前置过滤
- **位置**：[OccupiedSlotCacheSupport.java](../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/support/OccupiedSlotCacheSupport.java)、[OccupiedSlotOwnerRow.java](../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/dto/OccupiedSlotOwnerRow.java)、[OccupancySlotMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/mapper/OccupancySlotMapper.java#L100-L129)、[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L152-L258)、[L850-L954](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L850-L954)、[BookingCompensationService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java)、[BookingOrderEventService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingOrderEventService.java)
- **现象**：（已解决）并发抢同一时段时，全部请求原在进入 Redis 锁前先查 `booking_idempotency` 并执行规则报价（冷缓存时击穿 `venue-service`）；胜出者放锁后缺乏已占片前置过滤，后续注定失败的请求仍反复抢锁并开启 InnoDB 写事务写入三张表后再撞 `occupancy_slot` 主键唯一约束整事务回滚。现已重构为“入口粗粒度日期拦截 + Redis 已占短缓存（存 `ownerUserId`，`HELD` 按 `min(30s, 剩余占用秒数)` / `CONFIRMED` 30s，全 8 处释放 `afterCommit` 主动失效）+ MySQL 主键只读快检按需回填 + 锁前拦截首波并发 + 事务内优先插入 `occupancy_slot`”四层防线。

### I-15：缺少限流、可控连接池、网关超时与非核心调用隔离
- **位置**：[GatewayRateLimitFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayRateLimitFilter.java)、[GatewayRateLimitProperties.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/config/GatewayRateLimitProperties.java)、[token_bucket_rate_limit.lua](../../gateway-service/src/main/resources/redis/token_bucket_rate_limit.lua)、[gateway-service/application.yaml](../../gateway-service/src/main/resources/application.yaml)、[GatewaySecurityConfiguration.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/config/GatewaySecurityConfiguration.java)、[VenueServiceClientConfiguration.java](../../booking-service/src/main/java/com/sportsvenue/booking/config/VenueServiceClientConfiguration.java)、[OrderServiceClientConfiguration.java](../../booking-service/src/main/java/com/sportsvenue/booking/config/OrderServiceClientConfiguration.java)、[order UserServiceClientConfiguration.java](../../order-service/src/main/java/com/sportsvenue/order/config/UserServiceClientConfiguration.java)、[venue UserServiceClientConfiguration.java](../../venue-service/src/main/java/com/sportsvenue/venue/config/UserServiceClientConfiguration.java)、[UserProfileClient.java](../../order-service/src/main/java/com/sportsvenue/order/order/support/UserProfileClient.java)
- **现象**：
  1. （已解决）网关原无限流保护，高开销 BCrypt 登录/注册与热点交易写接口直接暴露；现已接入兼容 Redis 3.0~7.x/Cluster 的分级令牌桶限流（认证按 IP、交易写按 `X-User-Id`，超限返回统一 `429 RATE_LIMITED` + `Retry-After`）。
  2. （已解决）4 处内部 `RestClient` 原均使用 `SimpleClientHttpRequestFactory`（默认每目标仅 5 条空闲复用连接且连接/读超时未分离）；现已统一升级为 JDK 21 原生 `JdkClientHttpRequestFactory`（`HTTP/1.1` + 独立 2s 连接超时）。
  3. （已解决）网关原缺代理 `response-timeout` 及 Netty 空闲连接驱逐（`PrematureCloseException` 风险），且 `order-service` 非核心 `UserProfileClient` 与主交易共用客户端；现已补齐网关与 `userServiceWebClient` 的连接超时/响应超时/30s 空闲驱逐，并为 `UserProfileClient` 拆分独立短超时客户端（1s/1.5s）+ 16 并发信号量舱壁降级。

### I-16：基础配置缺默认 Redis 超时 & 多 Key Lua 不兼容 Redis Cluster
- **位置**：[gateway/application.yaml](../../gateway-service/src/main/resources/application.yaml)、[user/application.yaml](../../user-service/src/main/resources/application.yaml)、[booking/application.yaml](../../booking-service/src/main/resources/application.yaml)、[SlotRedisLockSupport.java](../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/support/SlotRedisLockSupport.java#L112-L117)、[OccupiedSlotCacheSupport.java](../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/support/OccupiedSlotCacheSupport.java#L233-L236)、[rotate_refresh_session.lua](../../user-service/src/main/resources/redis/rotate_refresh_session.lua)、[revoke_current_session.lua](../../user-service/src/main/resources/redis/revoke_current_session.lua)、[RefreshSessionService.java](../../user-service/src/main/java/com/sportsvenue/user/security/session/RefreshSessionService.java#L163-L300)
- **现象**：
  1. （已解决）入库的基础 `application.yaml` 原未配置 `spring.data.redis.timeout`，现已在 `gateway`/`user`/`booking-service` 统一补齐默认 `2s`（与 `venue-service` 齐平）。
  2. （已解决）`booking-service` 多片锁与已占缓存已引入 `{courtId}` Hash Tag 确保同槽；`user-service` 刷新轮换与退出登录 Lua 脚本已重构为仅操作 `auth:session:{sid}` 的单 Key 原子 CAS，配合应用侧反查索引清理，彻底兼容 Redis Cluster。

### I-17：历史表无过期清理 & 缺少 `X-Request-Id`/MDC 追踪与运行指标
- **位置**：[RequestIdContext.java](../../common/src/main/java/com/sportsvenue/common/web/RequestIdContext.java)、[RequestIdServletFilter.java](../../common/src/main/java/com/sportsvenue/common/web/RequestIdServletFilter.java)、[RequestIdClientHttpRequestInterceptor.java](../../common/src/main/java/com/sportsvenue/common/web/RequestIdClientHttpRequestInterceptor.java)、[CommonWebAutoConfiguration.java](../../common/src/main/java/com/sportsvenue/common/web/CommonWebAutoConfiguration.java)、[GatewayRequestIdFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayRequestIdFilter.java)、[AdminAuditService.java](../../user-service/src/main/java/com/sportsvenue/user/audit/service/AdminAuditService.java#L41)、[VenueAuditService.java](../../venue-service/src/main/java/com/sportsvenue/venue/audit/service/VenueAuditService.java#L45)、[BookingHistoryCleanupService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingHistoryCleanupService.java)、[OrderHistoryCleanupService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderHistoryCleanupService.java)、[BookingMetricsCollector.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/support/BookingMetricsCollector.java)、[OrderMetricsCollector.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/support/OrderMetricsCollector.java)
- **现象**：
  1. （已解决）`booking_idempotency`、`order_idempotency`、`message_outbox`、`message_inbox` 原无定期清理任务；现已接入按小时小批量（500 行 × 最多 20 批）有界清理服务，严格排除 `PROCESSING`/`COMPENSATING`/`RETRY`/`PENDING`/`SENDING`/`DEAD` 记录。
  2. （已解决）全服务原缺 `X-Request-Id` 与 MDC 日志透传且审计表 `trace_id` 硬编码 `null`；现已由网关 + `common` 自动装配统一生成/清洗/透传并填充审计表 `trace_id`（`ApiResult` JSON 严格不加 `traceId`）。
  3. （已解决）5 个服务原仅暴露 `health,info`；现已统一暴露 `health,info,metrics` 并新增补偿任务、发件箱、收件箱积压 Gauge、历史清理 Counter 与网关限流拒绝 Counter。

# 后端已知问题清单

> **覆盖范围**：`common`、`gateway-service`、`user-service`、`venue-service`、`booking-service`、`order-service` 及 4 套数据库 DDL（不含测试）。  
> **说明**：本文档仅客观记录当前存在的问题，与 [roadmap.md](roadmap.md) 中的 `I-01` ~ `I-18` 一一对应。

---

## 问题总览

| 编号       | 归属模块                       |                     状态                     | 问题摘要                                                                   |
| :------- | :------------------------- | :----------------------------------------: | :--------------------------------------------------------------------- |
| **I-01** | 全部 4 个业务库                  | 已解决（见 [i-01](records/i-01-db-indexes.md)）  | 缺少核心二级索引，写路径触发 InnoDB 全表 Next-Key 锁，高频查询全表扫描与前导 `%` 模糊查                |
| **I-02** | `booking-service`          | 已解决（见 [i-02](records/i-02-booking-order-consistency.md)） | `OrderServiceClient` 4xx/404 误判为确定性拒绝/不存在；建单与退款回调缺 CAS 影响行数校验；15 秒宽限期慢请求竞态 |
| **I-03** | `booking-service`          |                    待处理                     | 支付后二次取消的补偿去重键冲突导致补偿丢失；`booking_idempotency` 存在状态滞留与 `result_code` 截断   |
| **I-04** | `common`、`order-service`   |                    待处理                     | `@PreAuthorize` 拒绝与部分 Spring MVC 4xx 异常被全局兜底拦截为 HTTP 500               |
| **I-05** | `gateway-service`          |                    待处理                     | 鉴权过滤器的错误捕获覆盖下游转发链，下游故障均被误报为认证服务不可用                                     |
| **I-06** | `gateway-service`          |                    待处理                     | `/internal/**` 封堵过滤器实为死代码，且缺少统一错误处理器与 CORS 配置                          |
| **I-07** | `gateway`、`user-service`   |                    待处理                     | 网关鉴权无缓存，每请求同步穿透 `user-service` 与 2 次 MySQL 查询                          |
| **I-08** | `venue`、`booking-service`  |                    待处理                     | 场馆发现、详情与可约时间片零缓存，单次可约查询触发多条 SQL 与远程调用                                  |
| **I-09** | `booking`、`order-service`  |                    待处理                     | `BigDecimal` 先 `setScale(2)` 后校验上限，存在大指数 OOM/CPU DoS 风险                |
| **I-10** | 4 个业务服务                    |                    待处理                     | 多处数据库事务内嵌套同步远程 HTTP 调用或耗时 BCrypt / Redis 操作                            |
| **I-11** | `order`、`gateway`、`common` |                    待处理                     | 订单冲突分支将底层 SQL 异常消息直出客户端；单号取模存在碰撞；`refund_status = FAILED` 死路与网关头透传边界不严 |
| **I-12** | `user`、`venue-service`     |                    待处理                     | 最后管理员保护存在 MVCC 快照竞态；治理申诉审批与直接恢复存在 AB-BA 死锁                             |
| **I-13** | `booking-service`          |                    待处理                     | 热点抢单在进锁前穿透 `venue-service` 与数据库；锁释放后无已占片快速过滤且逐条插表                      |
| **I-14** | `booking`、`user-service`   |                    待处理                     | 多 Key Redis Lua 脚本不兼容 Redis Cluster，且所有服务未配置 Lettuce 超时（默认 60s）        |
| **I-15** | `gateway` + 3 个业务服务        |                    待处理                     | 网关无限流、缺代理响应超时与 Netty 空闲驱逐；内部 `RestClient` 无连接池与熔断                      |
| **I-16** | `order`、`booking-service`  |                    待处理                     | Outbox 纯轮询高延迟与租约覆盖隐患；RocketMQ 无保序、Consumer 不重连与 Inbox 死锁               |
| **I-17** | `order`、`booking-service`  |                    待处理                     | 定时任务共用单线程调度池且无多实例防重；补偿扫描存在 `DEAD` 任务队头阻塞                               |
| **I-18** | 全模块                        |                    待处理                     | 幂等表与消息表无过期清理；缺少全链路追踪、监控指标与 500 排障日志                                    |

---

## 问题明细

### I-01：数据库缺少二级索引、绕过已有索引与前导通配符查询
- **位置**：[booking-service.sql](../../database/booking-service.sql)、[order-service.sql](../../database/order-service.sql)、[venue-service.sql](../../database/venue-service.sql)、[user-service.sql](../../database/user-service.sql)、[OccupancySlotMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/mapper/OccupancySlotMapper.java#L44-L103)、[BookingIdempotencyMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingIdempotencyMapper.java#L45-L59)、[MessageOutboxMapper.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/mapper/MessageOutboxMapper.java#L16-L52)、[BookingMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingMapper.java#L16-L22)、[PaymentRecordMapper.java](../../order-service/src/main/java/com/sportsvenue/order/payment/mapper/PaymentRecordMapper.java#L36-L44)、[RefundRecordMapper.java](../../order-service/src/main/java/com/sportsvenue/order/refund/mapper/RefundRecordMapper.java#L40-L50)、[VenueMapper.java](../../venue-service/src/main/java/com/sportsvenue/venue/venue/mapper/VenueMapper.java#L13-L45)、[OrderService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L480)、[PriceRuleService.java](../../venue-service/src/main/java/com/sportsvenue/venue/pricing/service/PriceRuleService.java#L138-L170)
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

### I-03：支付后二次取消补偿失效与幂等记录滞留/截断
- **位置**：[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L592-L608)、[L921](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L921)、[CompensationTaskType.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/constant/CompensationTaskType.java#L20-L22)、[BookingIdempotencyMapper.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingIdempotencyMapper.java#L45-L59)
- **现象**：`RECONCILE_CANCEL_PENDING` 的 `source_event_id` 固定按 `bookingId` 生成，首次取消失败回退后再次取消时 `insertIgnore` 被忽略，异常时永久滞留 `CANCEL_PENDING`；`updateCompensatingByBookingId` 仅更新 `COMPENSATING` 不覆盖 `PROCESSING`；`booking_idempotency.result_code` 列宽 `VARCHAR(48)`，部分路径写入超长错误码会触发回滚。

### I-04：全局异常处理器吞掉权限与标准 MVC 4xx 异常
- **位置**：[ApiExceptionHandler.java](../../common/src/main/java/com/sportsvenue/common/web/ApiExceptionHandler.java#L30-L123)、[MerchantOrderController.java](../../order-service/src/main/java/com/sportsvenue/order/order/controller/MerchantOrderController.java#L22)、[AvailabilityController.java](../../booking-service/src/main/java/com/sportsvenue/booking/availability/controller/AvailabilityController.java#L38)
- **现象**：`@ExceptionHandler(Exception.class)` 截获 `@PreAuthorize` 的 `AuthorizationDeniedException`（普通用户访问 `/api/merchant/orders/**` 返回 500 而非 403），且未处理 `MissingServletRequestParameterException`、`NoResourceFoundException`、`HttpRequestMethodNotSupportedException`、`HandlerMethodValidationException` 等标准 4xx 异常。

### I-05：网关错误处理覆盖下游链，误报下游故障为认证异常
- **位置**：[GatewayAuthenticationFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayAuthenticationFilter.java#L106-L125)
- **现象**：`.onErrorResume(...)` 包裹了包含 `chain.filter(...)` 在内的整个响应式链，任何下游业务服务宕机或超时均被误报为 `503 AUTH_STATE_UNAVAILABLE`。

### I-06：网关 `/internal/**` 封堵失效，缺少统一错误处理与 CORS
- **位置**：[InternalPathBlockFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/InternalPathBlockFilter.java#L15-L44)、[gateway-service/application.yaml](../../gateway-service/src/main/resources/application.yaml#L13-L29)
- **现象**：`InternalPathBlockFilter` 实现 `GlobalFilter`（仅路由命中后触发），但路由表不含 `/internal/**`，外部请求落入默认 404 JSON；网关未配置自定义 `ErrorWebExceptionHandler` 与 `globalcors`，跨域 `OPTIONS` 预检请求会被下游安全链拒绝返回 401。

### I-07：网关鉴权无缓存，全量请求穿透 `user-service` 与 MySQL
- **位置**：[GatewayAuthenticationFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayAuthenticationFilter.java#L106-L115)、[InternalAuthorizationService.java](../../user-service/src/main/java/com/sportsvenue/user/auth/service/InternalAuthorizationService.java#L39-L61)
- **现象**：每笔受保护请求串行执行 1 次 Redis 会话检查 + 1 次同步 HTTP 调 `user-service` + 2 次 `user_db` 查询，`user-service` 及其数据库成为全平台吞吐上限与单点依赖。

### I-08：场馆发现、详情与可约时间片零缓存，校验与计算顺序不合理
- **位置**：[AvailabilityService.java](../../booking-service/src/main/java/com/sportsvenue/booking/availability/service/AvailabilityService.java#L68-L173)、[PublicVenueService.java](../../venue-service/src/main/java/com/sportsvenue/venue/discovery/service/PublicVenueService.java#L79-L186)、[VenueSlotPricingSupport.java](../../booking-service/src/main/java/com/sportsvenue/booking/shared/support/VenueSlotPricingSupport.java#L117-L188)
- **现象**：可约时间片、场馆详情与列表均无本地或 Redis 缓存；每次可约查询实时跨服务调 `venue-service`（触发 5~6 次 DB 查询）并查 `occupancy_slot`；日期合法性校验在远程调用之后；价格匹配对全部规则做多层嵌套线性扫描。

### I-09：`BigDecimal` 科学计数法 OOM/CPU DoS
- **位置**：[OrderService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L1168-L1181)、[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L1105-L1118)
- **现象**：`normalizeMoney` 先执行 `raw.setScale(2, RoundingMode.UNNECESSARY)` 再校验 `MAX_AMOUNT`，传入超大指数数值（如 `1e5000000`）会触发超大 `BigInteger` 分配导致内存溢出或 CPU 阻塞。

### I-10：长事务内执行远程 HTTP、BCrypt 与 Redis I/O
- **位置**：[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L324-L337)、[L762-L773](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L762-L773)、[MerchantService.java](../../venue-service/src/main/java/com/sportsvenue/venue/merchant/service/MerchantService.java#L196-L249)、[VenueService.java](../../venue-service/src/main/java/com/sportsvenue/venue/venue/service/VenueService.java#L97-L100)、[RegistrationService.java](../../user-service/src/main/java/com/sportsvenue/user/auth/service/RegistrationService.java#L62-L118)、[AccountService.java](../../user-service/src/main/java/com/sportsvenue/user/account/service/AccountService.java#L113-L187)
- **现象**：预约幂等重放、商家入驻审批、场馆/场地/排期/价格/申诉写接口在 DB 事务内发同步 HTTP（商家审批远端提交但读超时回滚会造成跨服务状态分裂）；用户注册与改密在事务内执行 BCrypt cost 10 哈希与 Redis 写入，拉长连接池占用时间。

### I-11：SQL 异常泄露、单号取模碰撞、退款失败死路与头透传边界问题
- **位置**：[OrderService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L250-L281)、[L336](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L336)、[L1303-L1306](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L1303-L1306)、[RefundRecordService.java](../../order-service/src/main/java/com/sportsvenue/order/refund/service/RefundRecordService.java#L98-L101)、[GatewayAuthenticationFilter.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayAuthenticationFilter.java#L146-L160)、[GatewayHeaderAuthenticationFilter.java](../../common/src/main/java/com/sportsvenue/common/auth/support/GatewayHeaderAuthenticationFilter.java#L151-L161)
- **现象**：4 处订单冲突恢复分支将底层 MySQL 异常直出客户端；`buildOrderNo`/`buildRefundNo` 对雪花 ID 取模 `1_000_000` 同秒有碰撞风险；`executeRefundInTransaction` 未处理 `refund_status = 'FAILED'` 必返冲突；网关未剥离 `Authorization` 与外部 `X-Service-Key`；下游 `parseEpochSeconds` 未捕获 `DateTimeException`；`UserAuthorizationClient` 将任意 404/空 2xx 误判为用户不存在。

### I-12：最后管理员保护 MVCC 竞态 & 治理申诉 AB-BA 死锁
- **位置**：[AdminUserService.java](../../user-service/src/main/java/com/sportsvenue/user/admin/service/AdminUserService.java#L114-L127)、[UserRoleMapper.java](../../user-service/src/main/java/com/sportsvenue/user/role/mapper/UserRoleMapper.java#L67-L77)、[GovernanceAppealService.java](../../venue-service/src/main/java/com/sportsvenue/venue/appeal/service/GovernanceAppealService.java#L302-L331)、[MerchantService.java](../../venue-service/src/main/java/com/sportsvenue/venue/merchant/service/MerchantService.java#L314-L332)、[VenueService.java](../../venue-service/src/main/java/com/sportsvenue/venue/venue/service/VenueService.java#L421-L429)
- **现象**：停用管理员在 `lockActiveRole` 前执行普通 `SELECT` 固定了快照，计数查询无当前读锁，双管理员并发互停可绕过保护；申诉审批按 `governance_appeal -> merchant/venue` 加锁，直接恢复经 `@EventListener` 按相反顺序加锁，并发存在 AB-BA 死锁。

### I-13：热点抢单写路径前置穿透与循环逐条插表
- **位置**：[BookingService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L165-L202)、[L823-L847](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L823-L847)
- **现象**：并发抢同一时段时，全部请求在进入 Redis 锁前先查 `booking_idempotency` 并 HTTP 调 `venue-service`；锁释放后无已占片前置过滤，后续请求仍反复进 MySQL 事务循环逐条插 `booking_slot`/`occupancy_slot` 再撞唯一键回滚。

### I-14：Redis Cluster 不兼容与 Lettuce 60s 默认超时
- **位置**：[SlotRedisLockSupport.java](../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/support/SlotRedisLockSupport.java#L112-L116)、[rotate_refresh_session.lua](../../user-service/src/main/resources/redis/rotate_refresh_session.lua#L10-L12)、[revoke_current_session.lua](../../user-service/src/main/resources/redis/revoke_current_session.lua#L18)
- **现象**：多片锁 Key 缺 `{courtId}` Hash Tag，刷新/退出 Lua 脚本跨槽或动态拼 Key，在 Redis Cluster 下均报错；各服务未配 `spring.data.redis.timeout`（Lettuce 默认 60s），Redis 故障时长时间阻塞线程；`token_version` 递增未清理旧会话键。

### I-15：缺少限流、连接池化、熔断隔离与网关超时配置
- **位置**：[gateway-service/application.yaml](../../gateway-service/src/main/resources/application.yaml)、[GatewaySecurityConfiguration.java](../../gateway-service/src/main/java/com/sportsvenue/gateway/config/GatewaySecurityConfiguration.java#L36-L47)、[VenueServiceClientConfiguration.java](../../booking-service/src/main/java/com/sportsvenue/booking/config/VenueServiceClientConfiguration.java#L21)、[order UserServiceClientConfiguration.java](../../order-service/src/main/java/com/sportsvenue/order/config/UserServiceClientConfiguration.java#L16)
- **现象**：网关无限流（BCrypt 登录/注册与抢单无保护）、未配代理 `response-timeout`、`userServiceWebClient` 缺 Netty 空闲驱逐；内部 `RestClient` 均用无连接池的 `SimpleClientHttpRequestFactory`（5s+5s）且无熔断/舱壁隔离，非核心调用变慢会拖垮核心交易。

### I-16：Outbox 轮询延迟与租约覆盖、RocketMQ 乱序与收件箱死锁
- **位置**：[OrderOutboxRelayService.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/service/OrderOutboxRelayService.java#L49-L124)、[OrderEventRocketMqProducer.java](../../order-service/src/main/java/com/sportsvenue/order/outbox/support/OrderEventRocketMqProducer.java#L47-L101)、[OrderEventRocketMqConsumer.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/support/OrderEventRocketMqConsumer.java#L41-L101)、[BookingOrderEventService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingOrderEventService.java#L175-L185)、[MessageInboxService.java](../../booking-service/src/main/java/com/sportsvenue/booking/inbox/service/MessageInboxService.java#L29-L53)
- **现象**：Outbox 仅靠 2s 轮询（50 条/批无 drain）带来 0~2s 延迟；租约更新无 Fencing，`recoverStuckSending` 不递增 `attempt_count`；发送端无分区保序导致迟到 `OrderPaid` 晚于退款到达后循环 16 次进 DLQ；Consumer 启动失败永不重连、未使用 `SmartLifecycle`；Inbox 先 `SELECT FOR UPDATE` 再 `INSERT` 易触发间隙锁死锁。

### I-17：定时任务单线程阻塞、多实例重复抢占与 `DEAD` 任务饥饿
- **位置**：[OrderTimeoutCloseService.java](../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderTimeoutCloseService.java#L52-L86)、[BookingCompensationService.java](../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java#L94-L155)
- **现象**：`order-service` 与 `booking-service` 共用默认 1 线程 `@Scheduled` 池，单任务阻塞会饿死同服务其他定时任务；多实例部署无 `SKIP LOCKED` 或分布式锁防重；`reconcileStaleBookings` 固定 `LIMIT 20` + `insertIgnore`，堆积 20 条 `DEAD` 预约后会永久饿死后续异常预约并卡死 `active_unpaid_user_guard`。

### I-18：历史表无过期清理 & 缺少全链路追踪与运行监控
- **位置**：[booking-service.sql](../../database/booking-service.sql#L62-L123)、[order-service.sql](../../database/order-service.sql#L102-L145)、[ApiExceptionHandler.java](../../common/src/main/java/com/sportsvenue/common/web/ApiExceptionHandler.java#L110-L117)
- **现象**：`booking_idempotency`、`order_idempotency`、`message_outbox`、`message_inbox` 无清理任务持续膨胀；全服务无 `X-Request-Id`/MDC 追踪透传；`ApiExceptionHandler` 遇到 500 仅打异常类名缺排障上下文；缺少缓存、MQ、熔断与延迟监控指标。

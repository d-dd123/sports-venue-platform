# 后端问题对应解决方案

> **说明**：与 [known-issues.md](known-issues.md) 中的 `I-01` ~ `I-18` 一一对应。每个问题的具体解决方案在实际解决并验证后据实填入；改造前后实测数据见 `records/`。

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

### I-02：建单异常分支超卖风险与宽限期慢请求竞态
- 待解决后填入。

### I-03：支付后二次取消补偿失效与幂等记录滞留/截断
- 待解决后填入。

### I-04：全局异常处理器吞掉权限与标准 MVC 4xx 异常
- 待解决后填入。

### I-05：网关错误处理覆盖下游链，误报下游故障为认证异常
- 待解决后填入。

### I-06：网关 `/internal/**` 封堵失效，缺少统一错误处理与 CORS
- 待解决后填入。

### I-07：网关鉴权无缓存，全量请求穿透 `user-service` 与 MySQL
- 待解决后填入。

### I-08：场馆发现、详情与可约时间片零缓存，校验与计算顺序不合理
- 待解决后填入。

### I-09：`BigDecimal` 科学计数法 OOM/CPU DoS
- 待解决后填入。

### I-10：长事务内执行远程 HTTP、BCrypt 与 Redis I/O
- 待解决后填入。

### I-11：SQL 异常泄露、单号取模碰撞、退款失败死路与头透传边界问题
- 待解决后填入。

### I-12：最后管理员保护 MVCC 竞态 & 治理申诉 AB-BA 死锁
- 待解决后填入。

### I-13：热点抢单写路径前置穿透与循环逐条插表
- 待解决后填入。

### I-14：Redis Cluster 不兼容与 Lettuce 60s 默认超时
- 待解决后填入。

### I-15：缺少限流、连接池化、熔断隔离与网关超时配置
- 待解决后填入。

### I-16：Outbox 轮询延迟与租约覆盖、RocketMQ 乱序与收件箱死锁
- 待解决后填入。

### I-17：定时任务单线程阻塞、多实例重复抢占与 `DEAD` 任务饥饿
- 待解决后填入。

### I-18：历史表无过期清理 & 缺少全链路追踪与运行监控
- 待解决后填入。

# I-10 改造记录：调度线程池隔离、`DEAD` 任务队头饥饿修复与多实例 `SKIP LOCKED` 防重

> **关联条目**：[known-issues.md](../known-issues.md) `I-10`、[roadmap.md](../roadmap.md) `I-10`  
> **完成时间**：2026-12-24  
> **涉及模块**：`order-service`、`booking-service`（零表结构变更）

---

## 1. 改造前问题

1. **定时任务共用 Spring Boot 默认单线程池相互饿死**
   - `order-service`（`OrderOutboxRelayService` 2s 轮询 + `OrderTimeoutCloseService` 5s 扫描）与 `booking-service`（`BookingCompensationService` 5s 补偿 + 30s 僵尸对账）均未配置 `spring.task.scheduling.pool.size`，默认仅 1 个线程。
   - 一旦 RocketMQ 或 `order-service` 出现慢响应/超时，单轮 50 条 × 3s（150s）或 20 条 × 5s（100s）直接阻塞同服务的另一核心定时任务，导致超时订单长时间不关单或僵尸预约无法入队。
2. **`reconcileStaleBookings` 存在 20 条 `DEAD` 队头阻塞（Head-of-Line Starvation）**
   - `BookingMapper` 的 5 个 `findStale*` 查询（`ORDER_PENDING`/`PENDING_PAYMENT`/`CONFIRMING`/`RELEASING`/`CANCEL_PENDING`）均按时间升序 `LIMIT 20` 且未排除已有对应任务的预约，随后 `insertIgnore` 命中 `uk_booking_compensation_dedupe` 静默忽略。
   - 只要某中间态累计 20 条补偿已转 `DEAD` 的旧预约，每次扫描永远只捞出这 20 条并全部忽略，第 21 条及之后所有新卡住的预约将永久无法入队补偿；其中 `ORDER_PENDING`/`PENDING_PAYMENT` 对应用户的 `active_unpaid_user_guard` 会被永久卡死。
3. **多实例定时扫描无 `SKIP LOCKED` 与执行租约占领**
   - `BookingCompensationService` 没有任何占领态，多实例会 N 倍并发重复反查 `order-service`；
   - `OrderTimeoutCloseService` 多实例捞到相同 `order_id` 后逐条阻塞等行锁；
   - `OrderOutboxRelayService` 虽有 `claimForSending` CAS，但多实例仍会扫出同一批事件并互相竞争同一批行锁。

---

## 2. 核心改动

### 2.1 定时调度线程池隔离与优雅停机
- [order-service/application.yaml](../../../order-service/src/main/resources/application.yaml)、[booking-service/application.yaml](../../../booking-service/src/main/resources/application.yaml)：
  - 分别配置 `spring.task.scheduling.pool.size: 4`、独立线程前缀（`order-scheduler-` / `booking-scheduler-`）与 `shutdown.await-termination: true`（`10s`），各定时任务互不阻塞。

### 2.2 消除 5 类 `findStale*` 的 `DEAD` 队头阻塞
- [BookingMapper.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingMapper.java)：
  - 全部 5 个 `findStale*` 查询追加精准命中唯一索引 `uk_booking_compensation_dedupe (task_type, booking_id, source_event_id)` 的 `AND NOT EXISTS (...)` 过滤（其中 `findStaleCancelPending` 对齐 I-06 版本化键 `CONCAT('RECONCILE_CANCEL_PENDING:', b.booking_id, ':v', b.version)`），已有补偿任务（含 `PENDING`/`RETRYING`/`DEAD`）的旧预约直接跳过，新卡住的预约永不被饿死。

### 2.3 三大定时扫描器统一升级 MySQL 8 `FOR UPDATE SKIP LOCKED` 与租约 Fencing（零改表）
- **`booking-service` 补偿执行器**：
  - [BookingCompensationProperties.java](../../../booking-service/src/main/java/com/sportsvenue/booking/config/BookingCompensationProperties.java)、[booking-service/application.yaml](../../../booking-service/src/main/resources/application.yaml)：新增 `booking.compensation.task-lease-seconds`（默认 `60s`，保底 ≥ `max(30s, orderServiceTimeout * 3)`）。
  - [BookingCompensationTaskMapper.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingCompensationTaskMapper.java)、[BookingCompensationService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java)：
    - `processDueCompensationTasks` 改为先在短事务内执行 `findDueTasksForUpdateSkipLocked` + `claimForExecution`（不改表与 `CHECK` 约束，复用 `task_status = 'RETRYING'` 并将 `next_attempt_at` 原子推迟到 `leaseUntilUtc`），提交释放行锁后再在事务外逐条反查 `order-service`；节点崩溃后租约到期自动由其他节点接管；
    - 全部 5 处 `markRetry`/`markDead` 追加 `AND next_attempt_at = #{expectedLeaseUntilUtc}` 租约 Fencing，防止 GC 暂停苏醒的旧节点覆盖新租约。
- **`order-service` 超时关单**：
  - [OrderMapper.java](../../../order-service/src/main/java/com/sportsvenue/order/order/mapper/OrderMapper.java)、[OrderTimeoutCloseService.java](../../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderTimeoutCloseService.java)：
    - 改为最多 `batchSize` 次独立短事务调用 `findNextExpiredPendingOrderForUpdateSkipLocked`（命中 `idx_orders_status_deadline`，`LIMIT 1 FOR UPDATE SKIP LOCKED`），同事务内原子关单并落库 Outbox，多实例零锁等待、横向分片执行。
- **`order-service` Outbox 批捞占领**：
  - [MessageOutboxMapper.java](../../../order-service/src/main/java/com/sportsvenue/order/outbox/mapper/MessageOutboxMapper.java)、[OrderOutboxRelayService.java](../../../order-service/src/main/java/com/sportsvenue/order/outbox/service/OrderOutboxRelayService.java)：
    - 每批 drain 改为先在极短事务内调用 `findDueEventsForUpdateSkipLocked`（直接返回完整实体，省去每批 N 次 `selectById`）并批量 `claimForSending` 写入租约，释放行锁后再在事务外投递 RocketMQ，消除多实例抢同一批行锁的争用。

---

## 3. 前后变化对比

| 维度 | 改造前 | 改造后 |
| :--- | :--- | :--- |
| 定时任务线程隔离 | 默认 1 线程，单任务慢请求饿死同服务任务 100~150s+ | 双服务均配独立 4 线程池 + 10s 优雅停机，任务互不阻塞 |
| 20 条 `DEAD` 预约堆积 | `findStale*` 永远捞出最老 20 条并被 `insertIgnore` 忽略，后续预约永久饿死 | `NOT EXISTS` 精确命中 `uk_booking_compensation_dedupe` 过滤已有任务，零队头阻塞 |
| 多实例定时并发防重 | 补偿无占领态（N 倍重复反查）；关单/Outbox 撞同批行锁 | 3 类扫描统一使用 MySQL 8 `FOR UPDATE SKIP LOCKED` + 租约占领 + Fencing，零表结构变更 |

---

## 4. 验证结果

- 执行 `mvn -o verify` 全模块离线构建验证：全部 7 个模块 `BUILD SUCCESS`（0 错误）。

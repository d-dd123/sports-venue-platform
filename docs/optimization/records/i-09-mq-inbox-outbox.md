# I-09 改造记录：Inbox 间隙锁死锁、Consumer 自动重连、迟到 `OrderPaid` 防进 DLQ 与 Outbox 投递加固

> **关联条目**：[known-issues.md](../known-issues.md) `I-09`、[roadmap.md](../roadmap.md) `I-09`  
> **完成时间**：2026-12-24  
> **涉及模块**：`booking-service`、`order-service`（零表结构变更）

---

## 1. 改造前问题

1. **Inbox 先查后插触发 InnoDB Gap Lock 死锁（Error 1213）**
   - `MessageInboxService.claimInCurrentTransaction` 原先对 `(consumer_name, event_id)` 先执行 `SELECT ... FOR UPDATE`，未命中再 `INSERT`。
   - 订单事件 ID 按雪花 ID 单调递增（如 `ORDER_PAID:{snowflakeId}`），在 InnoDB `REPEATABLE READ` 下，2~8 个消费线程正常并发消费**不同订单**时，空查都会在主键尾部同一间隙加 Gap X 锁，随后执行 `INSERT` 申请 Insert Intention Lock 互相阻塞，直接触发死锁（Error 1213）。
2. **RocketMQ Consumer 启动失败永不重连且停机顺序不受控**
   - `OrderEventRocketMqConsumer` 原在 `@PostConstruct` 中启动，异常被 `catch` 吞掉且没有任何重试逻辑；若 RocketMQ 晚启或瞬断，消费者永久停摆且 `/actuator/health` 仍返回 UP；启动中途失败时半初始化的 `DefaultMQPushConsumer` 也未做资源清理。
   - `@PreDestroy` 停机无法保证先停消费再关数据源，停机窗口内易产生消费异常。
3. **发送端无分区保序，迟到 `OrderPaid` 遇已退款 `CANCELLED` 进 DLQ**
   - `OrderEventRocketMqProducer` 原默认轮询发送，同一订单的 `OrderPaid` 与 `ORDER_REFUNDED` 可能落入不同队列乱序到达。
   - 当定时补偿先将预约推进 `CONFIRMED` 且退款推进 `CANCELLED` 后，迟到的 `OrderPaid` 到达 `BookingOrderEventService.handleOrderPaidInTx` 时落入 `CLOSED_BOOKING_STATUSES` 分支不断回滚重试，最终 16 次耗尽进入 DLQ。
4. **Outbox 轮询延迟高、单批吞吐低、租约回收不计数且缺少 Fencing**
   - `OrderOutboxRelayService` 仅靠 2 秒轮询且每次固定只捞 50 条无 drain 循环，支付/取消后必有 0~2s 延迟，积压场景吞吐上限被卡死在 ≤25 条/s。
   - `MessageOutboxMapper.recoverStuckSending` 回收超时 `SENDING` 租约时不递增 `attempt_count`，毒丸崩溃或写库异常会无限循环永不转 `DEAD`。
   - `markSent` / `markRetry` / `markDead` 仅校验 `publish_status = 'SENDING'`，缺少租约 Fencing 条件，多实例下旧实例 GC 暂停后苏醒可能覆盖新实例已接管的新租约状态。

---

## 2. 核心改动

### 2.1 `booking-service`：Insert-First 消除 Inbox 间隙锁死锁
- [MessageInboxMapper.java](../../../booking-service/src/main/java/com/sportsvenue/booking/inbox/mapper/MessageInboxMapper.java)：新增 `insertIgnoreProcessing`（`INSERT IGNORE`）与无锁主键点查 `findProcessStatus`。
- [MessageInboxService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/inbox/service/MessageInboxService.java)：`claimInCurrentTransaction` 改为先 `insertIgnoreProcessing`（返回 `1` 直接持有行 X 锁，不产生 Gap X 锁）；仅在返回 `0`（主键已存在或并发冲突）时调用 `findByKeyForUpdate`（命中已有主键行仅加 Record Lock，不加 Gap Lock）；新增 `isDone` 供只读快判。

### 2.2 `booking-service`：Consumer 升级 `SmartLifecycle` 与后台自动重连
- [BookingRocketMqProperties.java](../../../booking-service/src/main/java/com/sportsvenue/booking/config/BookingRocketMqProperties.java)、[booking-service/application.yaml](../../../booking-service/src/main/resources/application.yaml)：新增 `booking.rocketmq.reconnect-interval-ms`（默认 `10000`）。
- [OrderEventRocketMqConsumer.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/support/OrderEventRocketMqConsumer.java)：改为实现 `SmartLifecycle`（phase 为 `Ordered.LOWEST_PRECEDENCE - 100`，所有 Bean 就绪后晚启、停机时最先停止）；启动失败先清理半初始化实例，再拉起守护单线程定时重连器直至启动成功自动退出；停机时同步停止重连器与消费端。

### 2.3 `booking-service`：迟到 `OrderPaid` 识别已退款 `CANCELLED` 优雅收敛
- [BookingOrderEventService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingOrderEventService.java)：`handleOrderPaidInTx` 遇到 `CANCELLED` 时，先做本地 `message_inbox` 快判（`ORDER_REFUNDED:{orderId}` 已 `DONE` 且 `orderId` 一致则直接 `markDone`）；否则回滚并在**事务外**反查 `orderServiceClient.getOrderByBookingId`，确认订单权威状态为 `REFUNDED` 且 `orderId` 匹配时开启短事务标记 `OrderPaid` 为 `DONE` 返回成功，彻底避免进入 DLQ；对于 `EXPIRED`、`CREATE_FAILED` 或非 `REFUNDED` 异常状态仍保留告警与重试底线。

### 2.4 `order-service`：发送分区保序、事务后异步唤醒 + 多批 drain、租约计数与 Fencing
- [OrderEventRocketMqProducer.java](../../../order-service/src/main/java/com/sportsvenue/order/outbox/support/OrderEventRocketMqProducer.java)：`send` 接收 `shardingKey`（`aggregateId`，即 `orderId`），通过 `MessageQueueSelector`（`Math.floorMod(hash, mqs.size())`）按订单路由至同一队列；启动失败时自动清理半初始化生产者。
- [MessageOutboxMapper.java](../../../order-service/src/main/java/com/sportsvenue/order/outbox/mapper/MessageOutboxMapper.java)：
  - `recoverStuckSending(nowUtc, maxAttempts)` 每次回收超时 `SENDING` 租约时先依据 `attempt_count + 1 >= maxAttempts` 判定转 `DEAD` 或 `RETRY`，再执行 `attempt_count = attempt_count + 1`（避免 MySQL `SET` 从左到右求值坑）；
  - `markSent`、`markRetry`、`markDead` 全部增加 `AND next_attempt_at = #{expectedLeaseUntilUtc}` 租约 Fencing 条件。
- [OrderRocketMqProperties.java](../../../order-service/src/main/java/com/sportsvenue/order/config/OrderRocketMqProperties.java)、[order-service/application.yaml](../../../order-service/src/main/resources/application.yaml)：新增 `order.rocketmq.max-batches-per-run`（默认 `20`）。
- [OrderOutboxRelayService.java](../../../order-service/src/main/java/com/sportsvenue/order/outbox/service/OrderOutboxRelayService.java)、[OrderOutboxService.java](../../../order-service/src/main/java/com/sportsvenue/order/outbox/service/OrderOutboxService.java)：
  - `publishDueEvents` 改为最多连续 `maxBatchesPerRun` 批的 drain 循环（清空或无新占领即停），解除 25 条/s 吞吐瓶颈；
  - 状态回写均携带 `leaseUntilUtc` 并校验影响行数，租约失效时仅打 `WARN` 不覆盖新租约；
  - `OrderOutboxService` 落库后通过 `TransactionSynchronization.afterCommit` 触发 `OrderOutboxRelayService.requestAsyncPublish(eventId)`（1~2 线程 + 256 有界队列 + `DiscardPolicy`），正常流量下实现毫秒级异步投递，满载时无阻塞降级由定时 drain 兜底。

---

## 3. 前后变化对比

| 维度 | 改造前 | 改造后 |
| :--- | :--- | :--- |
| 并发消费不同订单 `message_inbox` | `SELECT FOR UPDATE` 锁空隙 + `INSERT` 触发 InnoDB Gap Lock 死锁（Error 1213） | `INSERT IGNORE` 仅申请 Insert Intention Lock，并发不同订单零 Gap 锁冲突 |
| RocketMQ 晚启或启动瞬断 | `@PostConstruct` 吞异常，永久停止消费且无重连 | `SmartLifecycle` 晚启先停；启动失败按 10s 自动后台重连直至恢复 |
| 补偿+退款后的迟到 `OrderPaid` | 归入关闭终态报错，重试 16 次后落入 DLQ | 发送按 `orderId` 分区路由；消费端本地快判 + 事务外核实 `REFUNDED` 后直接标记 `DONE` |
| Outbox 延迟与积压吞吐 | 必等 0~2s 轮询，单批 50 条上限 ≤25 条/s | 事务提交后毫秒级有界异步投递 + 定时最多 20 批（1000 条/轮）drain |
| Outbox 超时租约与多实例并发 | `recoverStuckSending` 不计数致毒丸无限循环；状态回写无租约 Fencing | 回收递增 `attempt_count` 达上限转 `DEAD`；回写严格校验 `next_attempt_at = expectedLeaseUntilUtc` |

---

## 4. 验证结果

- 执行 `mvn -o verify` 全模块离线构建验证：`common`、`gateway-service`、`user-service`、`venue-service`、`booking-service`、`order-service` 全部 `BUILD SUCCESS`（0 错误）。

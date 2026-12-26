# I-14 改造记录：热点预约抢占链路优化（Redis 已占短缓存 + 四层递进防线）

> **关联条目**：[known-issues.md](../known-issues.md) `I-14`、[roadmap.md](../roadmap.md) `I-14`  
> **完成时间**：2026-12-26  
> **涉及模块**：`booking-service`（零表结构变更、零对外 API 契约变更）

---

## 1. 改造前问题

并发抢占同一场地同一时间片时，[BookingService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java) 存在四处严重浪费：
1. **胜出者放锁后缺乏已占片前置过滤（最核心）**：胜出者在本地写事务提交后（约 10~20ms）即通过 `finally` 释放 Redis 时间片锁 `booking:slot:lock:*`。后续涌入的全部失败请求仍能成功抢到 Redis 锁，进入 `executeHoldInTransaction` 开启完整 InnoDB 读写事务，连续向 `booking_idempotency`、`booking`、`booking_slot` 三张表写入 3~6 行数据及近 10 个二级索引后，直到最后一条 `INSERT occupancy_slot` 才撞主键抛 `DuplicateKeyException` 触发整事务 `ROLLBACK`，退出事务后还要在 `resolveHoldDuplicateConflict` 第 3 次查询 `booking_idempotency`。
2. **首波并发锁前穿透幂等表与场馆规则报价**：开抢第 0ms 涌入的全部并发请求，在进入 `tryLock` 前均先查 `booking_idempotency` 并跑完 `validateVenueAndQuote`（缓存冷启动或刚失效时会导致全量请求同时击穿 `venue-service`）。
3. **粗粒度日期拦截偏晚**：UTC±1 天日期边界校验原放在 `validateVenueAndQuote` 内部，位于 `booking_idempotency` 查询之后。
4. **事务内 `INSERT` 顺序倒置**：先插其余 3 张表、最后才插冲突概率最高的 `occupancy_slot`；即便 Redis 降级进事务，竞争失败也会白白写完 3 张表再回滚。

---

## 2. 核心改动

### 2.1 新增热点已占片短缓存与占座归属只读查询
- 新增 [OccupiedSlotOwnerRow.java](../../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/dto/OccupiedSlotOwnerRow.java) 并在 [OccupancySlotMapper.java](../../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/mapper/OccupancySlotMapper.java) 新增：
  - `findOccupiedSlotOwners`：走 `occupancy_slot` 聚簇主键 `PRIMARY (court_id, slot_start_at_utc)` 联查 `booking.user_id`、`occupancy_status` 与 `hold_expires_at`（纯只读、无事务、无写锁）；
  - `findSlotStartsByBookingId`：命中 `idx_occupancy_booking_status` 查出待释放时间片列表用于失效缓存。
- 新增 [OccupiedSlotCacheSupport.java](../../../booking-service/src/main/java/com/sportsvenue/booking/occupancy/support/OccupiedSlotCacheSupport.java)：
  - 维护 `booking:slot:occupied:{courtId}:{slotEpochSec}` -> `{ownerUserId}`；
  - `lookupOccupied` 通过单次 `MGET` 校验 1~4 个连续时间片：任一片被他人占用返回 `OccupiedByOther`（直接 **0 SQL** 返回 `409`）；全部属于当前用户返回 `OccupiedBySelf`（放行核查幂等表，100% 保障胜出者同 `Idempotency-Key` 重试回放）；未命中或 Redis 异常静默降级至 MySQL；
  - `markOccupiedAfterCommit` 在占片事务提交后、Redis 锁释放前无缝写入已占短标记（零空窗），`HELD` 状态 TTL 取 `min(30s, 距 hold_expires_at 剩余秒数)`、`CONFIRMED` 固定 `30s`；
  - `backfillOccupied` 在第 2 层 MySQL 主键快检命中后按需回填 `30s` 短缓存，确保超过 30 秒（如第 10 分钟待付款或第 20 分钟已付款）再来抢占时仅由首请求做一次只读主键查验并重建护盾；
  - `evictAfterCommit` 在释放占片事务提交后立即批量 `DEL`，恢复实时可约。

### 2.2 `BookingService` 四层递进抢单防线 + 全 8 处占片释放主动失效
- [BookingService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java)：
  1. **入口 0 I/O 拦截**：将 `validateCoarseBusinessDate` 提至 `createBooking` 最外层（位于全部 DB/Redis 访问之前）；
  2. **第 1 层（Redis 已占快检）**：`occupiedSlotCacheSupport.lookupOccupied` 拦截放锁后全部非本人持续抢单（0 SQL、0 报价、0 锁、0 事务）；
  3. **第 2 层（MySQL 主键只读快检）**：`findOccupiedSlotOwnersSafely` 兜底 Redis 未命中或过期场景并顺手按需回填短缓存；
  4. **第 3 层（先抢 Redis 互斥锁再查幂等与报价）**：`tryLockUser` -> `tryLock` 前置于 `findIdempotencySafely` 与 `validateVenueAndQuote` 之前，挡住开抢第 0ms 首波瞬时并发与冷缓存击穿；且 `matchedIdempotency` 与 `holdDuplicateConflict` 均在释放两把 Redis 锁后再执行幂等回放（延续 I-11 锁外 HTTP 原则）；
  5. **第 4 层（事务内优先写 `occupancy_slot`）**：`executeHoldInTransaction` 移除锁后重复幂等查表，校验未支付上限后优先插入 `occupancy_slot`（无物理外键），成功后再插入 `booking_idempotency`、`booking`、`booking_slot`，并注册 `markOccupiedAfterCommit`。
- **全 8 处占片释放接入 `afterCommit` 缓存失效**：
  - [BookingService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java)（建单被拒释放 1 处）；
  - [BookingCompensationService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java)（退款/关单/建单超时释放 3 处）；
  - [BookingOrderEventService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingOrderEventService.java)（消费 `OrderClosed` / `ORDER_REFUNDED` 释放 4 处）。

---

## 3. 改造前后 JMeter 实测对比

- **测试计划**：[i14-booking-hotspot.jmx](../../../perf/jmx/i14-booking-hotspot.jmx)（20 个独立账号 JWT，每次请求生成全新 `Idempotency-Key`，高并发抢占同一场地 `courtId=2127239649053671425` 同一时间片 `2026-12-30T01:00:00Z`，HTTP Keep-Alive 复用）
- **压测参数**：**50 线程、1 秒 Ramp-up、持续 15 秒**（改前改后完全同参数，测试前目标时间片均为 `AVAILABLE`，预热 20 个账号网关鉴权缓存）

| 指标 | 改造前（放锁后反复写 3 表再回滚） | 改造后（Redis 已占短缓存 + 四层防线） | 变化 |
| :--- | :---: | :---: | :---: |
| **15 秒总样本数** | `10,238` | **`20,488`** | **+100.1%（2.00×）** |
| **总吞吐量（TPS）** | `696.79 req/s` | **`1,399.26 req/s`** | **+100.8%（2.01×）** |
| **平均响应时间（Avg）** | `69.85 ms` | **`34.80 ms`** | **-50.2%** |
| **P50 / P90 / P95** | `56 / 105 / 139 ms` | **`29 / 51 / 69 ms`** | **P95 -50.4%** |
| **P99 响应时间** | `302 ms` | **`107 ms`** | **-64.6%** |
| **最大响应时间（Max）** | `3,697 ms` | **`1,190 ms`** | **-67.8%** |
| **成功抢单数（HTTP 200）** | `1`（零超卖） | **`1`（零超卖）** | 严格唯一胜出 |
| **业务冲突拒绝（HTTP 409）** | `10,237` | **`20,487`** | 0 SQL 快速拦截 |
| **异常错误率（Error%）** | `0.00%` | **`0.00%`** | 全程 0 错误 |

---

## 4. 构建与端到端功能验证

- **离线构建**：`mvn -o verify` 全部 7 个模块 `BUILD SUCCESS`。
- **日志核查**：20,488 次并发压测期间 `booking-service` 零 Redis 异常、零数据库错误告警。
- **4 项关键边界实测**：
  1. **胜出者同 `Idempotency-Key` 幂等重试**：用户 A 预约 `2026-12-30T02:00:00Z` 成功后，在 Redis 已占标记有效期内用同一 `Idempotency-Key` 立即重试 → 走 `OccupiedBySelf` 核查幂等表，原样返回 `200 SUCCESS` 与同一 `bookingId` / `orderId`（无误杀）；
  2. **其他用户快速拦截**：用户 B 并发请求同一时间片 → 第 1 层 Redis 直接拦截返回 `409 SLOT_ALREADY_OCCUPIED`；
  3. **取消释放即时失效（无需等待 30s TTL）**：用户 A 取消订单触发 RocketMQ `OrderClosed` 释放占片后，仅约 3 秒（远早于 30s TTL）用户 B 立即预约同一时间片 → 返回 `200 SUCCESS` 预约成功，随后取消清理；
  4. **入口粗粒度日期前置拦截**：请求 `businessDate=2099-01-01` → 入口 0 I/O 直接返回 `400 INVALID_BOOKING_REQUEST`。

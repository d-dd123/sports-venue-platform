# I-06：支付后二次取消补偿去重键冲突修复与 `booking_idempotency` 状态滞留治理

## 1. 解决的问题
1. **二次取消补偿丢失**：`booking_compensation_task` 建有唯一索引 `uk_booking_compensation_dedupe (task_type, booking_id, source_event_id)`，但 `RECONCILE_CANCEL_PENDING` 原先固定生成 `RECONCILE_CANCEL_PENDING:{bookingId}`。首次支付后取消失败并经补偿回退为 `CONFIRMED` 时，旧任务仅标 `DONE` 留表；用户再次发起取消时，`BookingService` 与 `BookingCompensationService` 的 `INSERT IGNORE` 均命中旧记录唯一键被静默忽略，若二次取消遇退款超时或 MQ 丢失，预约将永久卡死在 `CANCEL_PENDING`。
2. **`booking_idempotency` 永久滞留 `PROCESSING`（及晚到覆盖终态隐患）**：
   - `BookingIdempotencyMapper.updateCompensatingByBookingId` 原仅匹配 `operation_status = 'COMPENSATING'`，不覆盖 `PROCESSING`；当建单慢请求冲突、被拒清理失败或写库异常时，补偿与事件消费无法收敛处于 `PROCESSING` 的幂等记录，导致原 `Idempotency-Key` 重试永久返回 `409 BOOKING_IN_PROGRESS`。
   - `BookingIdempotencyMapper.updateStatus` 原无前置状态守卫，若快速到达的 MQ `ORDER_REFUNDED` 或补偿已先将幂等记录置为终态 `SUCCEEDED`/`FAILED`，晚到的 `markCancelCompensatingAndEnqueue` / `enterCompensationPending` 会把终态倒退回 `COMPENSATING`。
3. **列宽截断不一致**：`booking_idempotency.result_code` 列宽为 `VARCHAR(48)`，而部分写入点按 64 截断或未截断。

## 2. 改造内容
- **按预约版本号区分每轮取消补偿去重键**：
  - [CompensationTaskType.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/constant/CompensationTaskType.java#L24-L32) 新增 `cancelPendingSourceEventId(bookingId, bookingVersion)`，格式为 `RECONCILE_CANCEL_PENDING:{bookingId}:v{version}`（长度 ≤ 51 字符，满足 `VARCHAR(64)`）。
  - [BookingService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L628-L631) 与 [BookingCompensationService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java#L184-L199) 统一使用该方法：同一轮 `CANCEL_PENDING` 内（`booking.version` 相同）严格去重；回退 `CONFIRMED` 后二次取消时 `booking.version` 递增，生成全新去重键不再被历史 `DONE` 记录屏蔽。
- **幂等表状态收敛覆盖 `PROCESSING` 且禁止回退终态**：
  - [BookingIdempotencyMapper.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingIdempotencyMapper.java#L28-L68)：
    - `updateCompensatingByBookingId` 的 `WHERE` 条件扩展为 `AND operation_status IN ('PROCESSING', 'COMPENSATING')`（复用 `idx_booking_idem_booking_status` 索引）；
    - `updateStatus` 增加 `AND operation_status IN ('PROCESSING', 'COMPENSATING')` 守卫，防止晚到的 `COMPENSATING` 写入覆盖已终态的 `SUCCEEDED`/`FAILED` 记录。
- **统一按 48 字符截断 `result_code`**：
  - [BookingService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L514-L520)、[L616-L622](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L616-L622)、[L973-L979](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L973-L979)、[L1254-L1260](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L1254-L1260) 新增 `truncateResultCode`（上限 48）并统一应用。

## 3. 前后行为对比

| 场景 | 改造前 | 改造后 |
| :--- | :--- | :--- |
| 取消失败回退 `CONFIRMED` 后二次取消 | `source_event_id` 撞旧 `DONE` 任务被 `INSERT IGNORE` 静默丢弃，遇异常永久卡 `CANCEL_PENDING` | 带 `:v{booking.version}`，同轮去重、跨轮新建任务，补偿可靠收敛 |
| 建单慢请求冲突 / 清理失败后补偿收敛 | `updateCompensatingByBookingId` 命中 0 行，原幂等键永久滞留 `PROCESSING`（409） | 同时覆盖 `PROCESSING`/`COMPENSATING`，随预约状态一并收敛至终态 |
| MQ `ORDER_REFUNDED` 先于 `markCancelCompensatingAndEnqueue` 到达 | 晚到的 `updateStatus(..., COMPENSATING)` 把已 `SUCCEEDED` 幂等行倒退回 `COMPENSATING` | `updateStatus` 仅更新 `PROCESSING`/`COMPENSATING`，终态不被回退 |
| `result_code` 写入 | 分别按 64 截断或未截断（与 `VARCHAR(48)` 不匹配） | 统一按 48 字符截断 |

## 4. 构建验证
- `mvn -o verify`：全 7 个 Maven 模块均 `BUILD SUCCESS`（无需数据库 DDL 变更）。

# I-02：建单/退款回调状态机加固、`OrderServiceClient` 4xx 分类收紧与宽限期治理

## 1. 收紧 `OrderServiceClient` 的 4xx 分类与 404 业务码校验

### 解决的问题
- `createOrder` 与 `refundOrder` 原仅将 `401`/`403` 及 `ORDER_CREATION_IN_PROGRESS`/`ORDER_REFUND_IN_PROGRESS` 判为 `Unknown`，其余任意 `4xx`（含 `408`、`429`、非业务 `404` 或代理层无标准业务 `code` 的错误页）均被归为确定性 `Rejected`，可能触发误删占片或误回退退款状态。
- `getOrderByBookingId` 原捕获 `HttpClientErrorException.NotFound` 后直接返回 `OrderLookupOutcome.NotFound`，未校验响应体业务码是否为 `ORDER_NOT_FOUND`；若遇服务未就绪或代理层通用 404，会误导补偿将已有订单的预约判定为建单失败并放片。
- 修改文件：[OrderServiceClient.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/support/OrderServiceClient.java#L73-L210)

### 前后行为变化

| 调用场景 | 改造前 | 改造后 |
| :--- | :--- | :--- |
| `createOrder` 收到 `408` / `429` / `404` / 无业务 `code` 4xx | 归为 `CreateOrderOutcome.Rejected`（直接触发删占片与 `CREATE_FAILED`） | 归为 `CreateOrderOutcome.Unknown`（交由后台补偿对账收敛）；仅 `400`/`409`/`422` 且含非空业务 `code`（非 `ORDER_CREATION_IN_PROGRESS`）才判 `Rejected` |
| `getOrderByBookingId` 收到非业务 `404`（无 `ORDER_NOT_FOUND`） | 直接返回 `OrderLookupOutcome.NotFound` | 返回 `OrderLookupOutcome.Unavailable`（继续退避重试），仅 `code == "ORDER_NOT_FOUND"` 才判 `NotFound` |
| `refundOrder` 收到 `408` / `429` / 非业务 `404` / 无业务 `code` 4xx | 归为 `RefundOrderOutcome.Rejected`（可能触发回退 `CONFIRMED`） | 归为 `RefundOrderOutcome.Unknown`（保持 `CANCEL_PENDING` 交补偿收敛）；仅 `400`/`409`/`422` 或业务 `404(ORDER_NOT_FOUND)` 且含非空业务 `code` 才判 `Rejected` |

## 2. 加固 `BookingService` 建单与退款回调的状态机 CAS 校验

### 解决的问题
- `CreateOrderOutcome.Succeeded` 分支原调用 `markPendingPayment` 未带版本号且不校验影响行数，若慢请求耗时超过宽限期且补偿已将预约标为 `CREATE_FAILED` 释放占片，迟到的 `200 OK` 仍会提交幂等成功并向前端返回 `PENDING_PAYMENT` 幽灵单。
- `CreateOrderOutcome.Rejected` 分支原为状态机防御性缺口：先执行 `deleteHeldOrReleasingByBookingId` 再执行 `markCreateFailed` 且不检返回值（与全仓其余 5 处“先 CAS 改预约并校验 `updated == 1` 再删占片”的约束不一致）。
- `RefundOrderOutcome.Rejected` 分支原未校验 `revertCancelPendingToConfirmedByVersion` 影响行数，并发状态变化时可能误将取消幂等记录写为 `FAILED`。
- 修改文件：[BookingService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L498-L590)、[BookingService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L912-L1038)

### 前后行为变化

| 回调分支 | 改造前 | 改造后 |
| :--- | :--- | :--- |
| `CreateOrderOutcome.Succeeded` | 无版本更新且忽略返回值，直接返回 `200 PENDING_PAYMENT` | 改用 `markPendingPaymentByVersion` 并校验 `updated == 1`；若 `0` 行则回滚并回查最新 `booking`：已同单 `PENDING_PAYMENT`/`CONFIRMED` 正常返回，已 `CREATE_FAILED`/关闭终态记 `ERROR` 并抛 `BOOKING_STATE_CONFLICT`，其余转补偿 |
| `CreateOrderOutcome.Rejected` | 先删 `occupancy_slot` 再 `markCreateFailed`，忽略返回值 | 改为先 `markCreateFailedByVersion` 并校验 `updated == 1`；`0` 行直接回滚不碰占片与幂等表，登记对账任务并抛 `BOOKING_STATE_CONFLICT`；仅 `1` 行成功后才删占片并更新幂等状态 |
| `RefundOrderOutcome.Rejected` | `revertCancelPendingToConfirmedByVersion` 不检返回值即写 `FAILED` | 校验 `updated == 1` 才写幂等 `FAILED` 并抛冲突；`0` 行回滚并复核最新状态（已 `CANCELLED` 返回已退款取消结果，否则转入补偿收敛） |

## 3. 解耦并放大建单/退款宽限期

### 解决的问题
- 建单（`ORDER_PENDING`）与退款（`CANCEL_PENDING`）补偿共用 `orderCreateGraceSeconds`，默认仅 `15s`（代码中下限仅 `5s`），在 `order-service` 出现慢事务或锁等待时容易过早触发释放或回退。
- 修改文件：[BookingCompensationProperties.java](../../../booking-service/src/main/java/com/sportsvenue/booking/config/BookingCompensationProperties.java#L17-L20)、[application.yaml](../../../booking-service/src/main/resources/application.yaml#L44-L47)、[BookingCompensationService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java#L392-L394)、[BookingCompensationService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java#L673-L675)、[BookingCompensationService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingCompensationService.java#L816-L822)

### 前后配置变化

| 配置项 | 改造前 | 改造后 |
| :--- | :--- | :--- |
| `booking.compensation.order-create-grace-seconds` | 默认 `15s`（代码下限 `5s`） | 默认 `60s`（代码下限 `max(30s, orderServiceTimeout * 3)`） |
| `booking.compensation.order-refund-grace-seconds` | 无独立配置（复用建单 `15s`） | 独立配置，默认 `60s`（代码下限 `max(30s, orderServiceTimeout * 3)`） |

## 4. 构建与验证结果
- 执行 `mvn -o clean verify`：全 7 个 Maven 模块均 `BUILD SUCCESS`（仅改动 `booking-service`，未修改 `order-service` 契约与数据库结构）。

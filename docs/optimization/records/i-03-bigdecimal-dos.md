# I-03：`BigDecimal` 科学计数法 CPU/OOM DoS 修复

## 1. 解决的问题
- `BookingService.normalizeMoney` 与 `OrderService.normalizeMoney` 原逻辑先执行 `raw.stripTrailingZeros()` 和 `raw.setScale(2, RoundingMode.UNNECESSARY)`，最后才校验 `0 <= amount <= MAX_AMOUNT (9999999999.99)`；同时 4 个接收金额的请求 DTO 均只配置了 `@DecimalMin("0.00")`，缺少 `@DecimalMax("9999999999.99")`。
- Jackson 默认允许反序列化短文本科学计数法大指数数值（如 `1e5000000`，仅 9 字符）；其 `stripTrailingZeros().scale()` 为负数（`-5000000 <= 2`）会绕过小数位检查，随后 `setScale(2, UNNECESSARY)` 按 `10^(2 - scale)` 展开并分配巨型 `BigInteger`，可导致 CPU 飙升或内存溢出（且 `POST /api/orders/{orderId}/pay` 在查库前即触发）。

## 2. 改造内容
- **Service 层前置范围校验 + 基于去尾零值定标**：
  - [BookingService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L1208-L1220) 与 [OrderService.java](../../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L1169-L1181) 中的 `normalizeMoney` 改为：先用 O(1) 的 `raw.compareTo(BigDecimal.ZERO) < 0 || raw.compareTo(MAX_AMOUNT) > 0` 拦下所有越界与大指数输入，再 `stripTrailingZeros()` 校验 `scale <= 2`，最后对 `stripped` 调用 `setScale(2, RoundingMode.UNNECESSARY)`（兼顾 `0e5000000` / `0e-5000000` / `100.000` 等边界值）。
- **DTO 层补齐 `@DecimalMax` 声明式校验**：
  - [CreateBookingRequest.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/dto/CreateBookingRequest.java#L27-L30)（`expectedTotalAmount`）
  - [PayOrderRequest.java](../../../order-service/src/main/java/com/sportsvenue/order/order/dto/PayOrderRequest.java#L12-L16)（`amount`）
  - [InternalCreateOrderRequest.java](../../../order-service/src/main/java/com/sportsvenue/order/order/dto/InternalCreateOrderRequest.java#L41-L45)（`totalAmount`）
  - [InternalOrderSlotRequest.java](../../../order-service/src/main/java/com/sportsvenue/order/order/dto/InternalOrderSlotRequest.java#L20-L24)（`unitAmount`）

## 3. 前后效果对比（JDK 21 实测）

| 测试输入 | 改造前 | 改造后 |
| :--- | :--- | :--- |
| `1e500000` | `setScale(2)` 耗时 **165 ms**，分配 **1,660,971 bit** 巨型 `BigInteger` 后才报超限 | `compareTo` 直接拒绝（**71 μs**），零大整数分配 |
| `1e5000000` / `-1e5000000` | 展开 `10^5000002` 触发秒级 CPU 阻塞 / OOM | `compareTo` 直接拒绝（**31~34 μs**），零大整数分配 |
| `1e-5000000` | 校验小数位拒绝 | `stripped.scale() > 2` 直接拒绝（**37 μs**） |
| `0e5000000` / `0e-5000000` | 依赖 `raw.setScale(2)` | `stripped.setScale(2)` 归一化为 `0.00`（**7~14 μs**） |
| `100.000` / `9999999999.99` / `10000000000.00` / `12.345` | 正常通过 / 正常拒绝 | 行为完全一致（**7~17 μs**） |

## 4. 构建验证
- `mvn -o verify`：全 7 个 Maven 模块均 `BUILD SUCCESS`。

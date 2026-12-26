# I-13 改造记录：场馆发现、详情与可约规则快照共享 Redis 版本缓存与日期前置拦截

> **关联条目**：[known-issues.md](../known-issues.md) `I-13`、[roadmap.md](../roadmap.md) `I-13`  
> **完成时间**：2026-12-26  
> **涉及模块**：`venue-service`、`booking-service`（零表结构变更）

---

## 1. 改造前问题

1. **三大高频读接口零缓存，单次可约查询触发 1 次跨服务 HTTP + 8~9 次 SQL**
   - `GET /api/venues`（发现列表）：每次 4 次 `venue_db` SQL；
   - `GET /api/venues/{venueId}`（场馆详情）：每次 8 次 `venue_db` SQL；
   - `GET /api/venues/{venueId}/availability`（可约时间片）：每次 1 次同步 HTTP 调 `venue-service` `/internal/venues/{venueId}/booking-rules` + 7~8 次 `venue_db` SQL + 1 次 `booking_db` `occupancy_slot` 查询（下单 `POST /api/bookings` 报价复用同一接口）。
2. **`PublicVenueService` 重复查询 `merchant` 表**
   - `requireVisibleVenueEntity` 已执行 `merchantMapper.selectById` 查出 `MerchantEntity` 却直接丢弃，紧接着 `venueService.toVenueSummary` 再次 `merchantMapper.selectBatchIds` 重复查询；其中 `getVenueBookingRules` 甚至根本不使用 `merchantName`。
3. **日期越界缺不依赖时区的粗粒度前置拦截**
   - `AvailabilityService`（未来 29 天）与 `BookingService`（未来 6 天）的日期范围校验均放在跨服务调用 `venue-service` 之后，明显越界日期（如 `2099-01-01`）直接穿透至 `venue-service` 并可能污染按日期维度的缓存。

---

## 2. 核心改动

### 2.1 `venue-service`：消除重复查 `merchant`、引入共享 Redis 版本号缓存与全写点失效
- [venue-service/pom.xml](../../../venue-service/pom.xml)、[venue-service/application.yaml](../../../venue-service/src/main/resources/application.yaml)：引入 `spring-boot-starter-data-redis` 并配置默认 `spring.data.redis.timeout: 2s`。
- 新增 [VenueCacheSupport.java](../../../venue-service/src/main/java/com/sportsvenue/venue/shared/support/VenueCacheSupport.java)：
  - **版本号 Key O(1) 逻辑失效（兼容 Redis Cluster，杜绝 `KEYS/SCAN`）**：单场馆版本号 `venue:ver:{venueId}`、公开列表版本号 `venue:list:ver`；
  - **三类缓存 Key**：
    - 预约规则快照：`venue:rules:{venueId}:{ver}:{businessDate}`（TTL `300s ± 30s`；负缓存 `__NOT_FOUND__` TTL `30s`）；
    - 场馆公开详情：`venue:detail:{venueId}:{ver}`（TTL `300s ± 30s`；负缓存 TTL `30s`）；
    - 场馆发现列表：`venue:list:{listVer}:{sha256(canonicalQuery)}`（TTL `60s ± 10s`，仅缓存 `page <= 5` 防深分页占内存）；
  - **防旧值覆盖新版本**：查库前先读取版本号 `ver`，回填时严格写回查库前的 `ver` 对应 Key；写操作在 `TransactionSynchronization.afterCommit()` 递增版本号；Redis 异常降级直连 DB 不中断业务。
- [PublicVenueService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/discovery/service/PublicVenueService.java)、[VenueService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/venue/service/VenueService.java)：
  - `requireVisibleVenue` 返回 `(VenueEntity, merchantName)` 复用已查出的商家名，消除详情页重复查 `merchant`；`getVenueBookingRules` 改为直接查 `venueService.getOrderedVenueSportTypes`，消除无用的 `merchant` 查询；
  - `listPublicVenues`、`getPublicVenueDetail`、`getVenueBookingRules` 全面接入共享缓存与负缓存。
- **全写点 `afterCommit` 主动失效**：
  - [VenueService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/venue/service/VenueService.java)（6 个写方法：`createVenue` / `updateVenue` / `updateVenueStatus` / `reviewVenue` / `forceOfflineVenue` / `restoreVenue`）同时递增 `venue:ver:{venueId}` 与 `venue:list:ver`；
  - [MerchantService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/merchant/service/MerchantService.java) 发布 [MerchantStatusChangedEvent.java](../../../venue-service/src/main/java/com/sportsvenue/venue/merchant/dto/MerchantStatusChangedEvent.java)，由 `VenueService.onMerchantStatusChanged`（保持 `venue -> merchant` 单向依赖）批量递增该商家旗下全部场馆版本号与列表版本号；
  - [CourtService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/court/service/CourtService.java)（3 个写方法）、[ScheduleService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/schedule/service/ScheduleService.java)（3 个写方法）、[PriceRuleService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/pricing/service/PriceRuleService.java)（3 个写方法）全部在事务提交后递增 `venue:ver:{venueId}`。

### 2.2 `booking-service`：只读共享规则快照缓存 + 粗粒度日期前置拦截
- 新增 [VenueRulesCacheSupport.java](../../../booking-service/src/main/java/com/sportsvenue/booking/shared/support/VenueRulesCacheSupport.java) 并接入 [VenueRulesClient.java](../../../booking-service/src/main/java/com/sportsvenue/booking/shared/support/VenueRulesClient.java)：
  - `getVenueBookingRules` 优先只读命中共享 Redis `venue:ver:{venueId}` + `venue:rules:{venueId}:{ver}:{businessDate}`（命中即 **0 次跨服务 HTTP、0 次 `venue_db` SQL**，负缓存命中直接抛 404）；未命中或 Redis 异常平滑回源 `venue-service` 并由源端回填；`occupancy_slot` 始终保持实时查 `booking_db`。
- [AvailabilityService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/availability/service/AvailabilityService.java) 与 [BookingService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java)：
  - 在远程调用/查缓存前增加不依赖场馆时区的粗粒度日期边界校验 `[utcToday - 1, utcToday + MAX_ADVANCE_DAYS + 1]`（绝对覆盖全球所有 IANA 时区），明显越界日期 O(1) 返回 400；拿到规则后保留原精确 `venue.zoneId` 校验。

---

## 3. 改造前后 JMeter 实测对比

- **测试计划**：[i13-read-hotspots.jmx](../../../perf/jmx/i13-read-hotspots.jmx)（50% `GET /api/venues/{id}/availability` + 25% `GET /api/venues/{id}` + 25% `GET /api/venues`，20 个独立账号 JWT，Keep-Alive 复用，目标场馆 `venueId=2127239531701239810` 含 6 片场地）
- **压测参数**：预热 10 线程 5 秒；正式采样 **50 线程、3 秒 Ramp-up、持续 20 秒**（改前改后完全同参数）

| 维度 / 接口 | 指标 | 改造前（零缓存 + 重复 SQL） | 改造后（共享 Redis 版本缓存） | 变化 |
| :--- | :--- | :---: | :---: | :---: |
| **总体（TOTAL）** | 20 秒样本数 | `12,452` | **`27,476`** | **+120.7%（2.21×）** |
| **总体（TOTAL）** | TPS | `628.89 req/s` | **`1,389.92 req/s`** | **+121.0%（2.21×）** |
| **总体（TOTAL）** | Avg / P50 / P95 / P99 / Max | `73.76 / 74 / 101 / 124 / 373 ms` | **`33.35 / 32 / 48 / 60 / 105 ms`** | **Avg -54.8%，P99 -51.6%，Max -71.8%** |
| **`GET /api/venues/{id}/availability`** | TPS | `315.05 req/s` | **`695.37 req/s`** | **+120.7%（2.21×）** |
| **`GET /api/venues/{id}/availability`** | Avg / P95 / P99 | `77.28 / 106 / 134 ms` | **`34.32 / 49 / 61 ms`** | **Avg -55.6%，P99 -54.5%** |
| **`GET /api/venues/{id}`** | Avg / P95 / P99 | `70.09 / 94 / 111 ms` | **`32.42 / 47 / 60 ms`** | **Avg -53.7%，P99 -45.9%** |
| **`GET /api/venues`** | Avg / P95 / P99 | `70.37 / 94 / 113 ms` | **`32.33 / 47 / 58 ms`** | **Avg -54.1%，P99 -48.7%** |
| 错误率 | Error% | `0.00%` | **`0.00%`** | 全程 0 错误 |

---

## 4. 构建与功能验证

- **离线构建**：`mvn -o verify` 全部 7 个模块 `BUILD SUCCESS`。
- **日志核查**：改造后经历 31,000+ 并发请求，`venue-service` 与 `booking-service` 零 Redis 降级告警，HikariPool 仅需 1 条初始化连接即完成全压测。
- **粗粒度日期拦截与 404 负缓存实测**：
  - 请求不存在场馆 + 越界日期 `GET /api/venues/999999999999999/availability?businessDate=2099-01-01` → 入口直接返回 `400 VALIDATION_ERROR`（未穿透 `venue-service`）；
  - 请求不存在场馆 + 合法日期 `GET /api/venues/999999999999999/availability?businessDate=2026-12-27` → 首次 `404` 耗时 `40ms`，二次命中共享 Redis 负缓存 `404` 耗时降至 `5ms`；
  - 详情不存在场馆 `GET /api/venues/999999999999999` → 首次 `9ms`，二次命中负缓存降至 `4ms`。

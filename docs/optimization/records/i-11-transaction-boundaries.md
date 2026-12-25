# I-11 改造记录：移除长事务内同步远程 HTTP 与耗时 BCrypt/Redis 操作

> **关联条目**：[known-issues.md](../known-issues.md) `I-11`、[roadmap.md](../roadmap.md) `I-11`  
> **完成时间**：2026-12-24  
> **涉及模块**：`venue-service`、`user-service`、`booking-service`（零表结构变更）

---

## 1. 改造前问题

1. **商家审核通过存在跨服务状态分裂与长行锁 HTTP**
   - `MerchantService.reviewApplication` 原使用 `@Transactional` 包裹整个 `APPROVE` 流程：先 `UPDATE merchant SET merchant_status = 'ACTIVE'` 持行 X 锁，再同步 HTTP 调用 `user-service`（`POST /internal/merchant-memberships`，5s 超时）。
   - 若 `user-service` 已提交成员激活与 `MERCHANT` 角色但返回响应时读超时/断网，`venue-service` 事务回滚将 `merchant` 退回 `PENDING`，造成跨服务状态分裂（后续若管理员误点 `REJECT` 将永久不一致）。
2. **`user-service` 事务内执行耗时 BCrypt 与 Redis 网络 IO**
   - `AccountService.changeCurrentPhone` 与 `changeCurrentPassword` 仅执行单条原子 CAS `UPDATE`，却加了 `@Transactional`，导致 1~2 次 BCrypt cost 10（~120~240ms）全程占用数据库连接。
   - `RegistrationService.register` 在 `@Transactional` 内执行 BCrypt 哈希（~120ms）与 2 次 Redis `SET`，高并发注册或 Redis 抖动易打满连接池。
3. **`venue-service` 13 个商家写接口与 `booking-service` 2 处二次幂等回放在事务内发只读 HTTP**
   - `VenueService`（3 个）、`CourtService`（3 个）、`ScheduleService`（3 个）、`PriceRuleService`（3 个）、`GovernanceAppealService`（1 个）共 13 个商家写接口在 `@Transactional` 首行同步调 `user-service` 查询 `merchantId`，远程超时 5s 直接占死 DB 连接。
   - `BookingService` 建单（`executeHoldInTransaction`，还套在 Redis 锁内）与支付后取消（`executeEnterCancelPendingInTransaction`）在同幂等键竞态命中已有记录时，直接在 DB 事务内调 `handleExisting*` 发起 `orderServiceClient.getOrderByBookingId` 远程 HTTP。

---

## 2. 核心改动

### 2.1 `venue-service`：解耦商家审批事务与跨服务激活
- [MerchantService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/merchant/service/MerchantService.java)：
  - 移除 `reviewApplication` 方法级 `@Transactional`，改用 `TransactionTemplate` 拆分为短事务 + 事务外远程激活：
    - `APPROVE`：短事务内 `selectByIdForUpdate` 置 `ACTIVE` 并写审计后立即提交释放行锁与连接；随后在事务外幂等调用 `userMembershipClient.activateMerchantMembership`。
    - 若远端返回确定性 404/409（明确未提交，如账号停用/冲突），短事务按 `afterVersion` CAS 回退回 `PENDING` 并记回滚审计；
    - 若远端超时/5xx（结果未知），**保留本地 `ACTIVE`** 防止误驳回导致永久分裂，记录 `ERROR` 并提示管理员再次点击通过幂等收敛。

### 2.2 `user-service`：移出事务内 BCrypt 与 Redis
- [AccountService.java](../../../user-service/src/main/java/com/sportsvenue/user/account/service/AccountService.java)：移除 `changeCurrentPhone` 与 `changeCurrentPassword` 上的 `@Transactional`（单条 CAS `UPDATE` 天然原子），直接调用 `revokeCurrentSessionBestEffort`，消除 120~240ms BCrypt 占连接。
- [RegistrationService.java](../../../user-service/src/main/java/com/sportsvenue/user/auth/service/RegistrationService.java)：改用 `TransactionTemplate`：在事务外查询 `USER` 角色、生成昵称、计算 BCrypt 哈希、通过 `IdWorker.getId()` 预生成雪花 `userId` 并创建 Redis 刷新会话；极短 DB 事务仅执行 `user_account` + `user_role` 两条 `INSERT`；若 DB 事务异常回滚则在事务外补偿删除刚建的 Redis 会话。同时实现“零 BCrypt/Redis 占连接”与“Redis 失败不留孤立账号、DB 失败清理 Redis”强语义。

### 2.3 `venue-service`：13 个商家写接口移出事务内只读 HTTP
- [VenueService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/venue/service/VenueService.java)：新增无事务 `resolveActiveMerchantId(AuthenticatedUser)`；`requireOwnedVenueForMerchantWrite(Long merchantId, Long venueId)` 与 `lockOwnedVenueForMerchantWrite(Long merchantId, Long venueId)` 改为纯本地 DB 校验（零 HTTP，行锁复用 `selectByIdForUpdate`）；`createVenue` / `updateVenue` / `updateVenueStatus` 先在事务外解析 `merchantId` 与校验入参，再开短事务写库。
- [CourtService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/court/service/CourtService.java)（`createCourt` / `updateCourt` / `updateCourtStatus`）、[ScheduleService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/schedule/service/ScheduleService.java)（`replaceVenueSchedules` / `upsertSpecialDateRule` / `deleteSpecialDateRule`）、[PriceRuleService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/pricing/service/PriceRuleService.java)（`createPriceRule` / `updatePriceRule` / `deletePriceRule`）、[GovernanceAppealService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/appeal/service/GovernanceAppealService.java)（`submitAppeal`）：全部改为事务外先解析 `merchantId`（及无 DB 依赖入参校验），再用 `TransactionTemplate` 执行纯本地 DB 写入。

### 2.4 `booking-service`：二次幂等回放移出 DB 事务与 Redis 锁
- [BookingService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java)：`HoldStepResult` 与 `CancelEnterStepResult` 改为携带 `BookingIdempotencyEntity existingIdempotency`，`executeHoldInTransaction` 与 `executeEnterCancelPendingInTransaction` 命中已有幂等记录后直接返回结束事务（建单路径还会先退出 `finally` 释放用户与时间片 Redis 锁），随后在事务外调用 `handleExistingIdempotency` / `handleExistingCancelIdempotency` 反查订单状态。

---

## 3. 前后变化对比

| 维度 | 改造前 | 改造后 |
| :--- | :--- | :--- |
| 商家审批 `APPROVE` | 事务内持行锁调 `user-service`；超时回滚致跨服务状态分裂 | 本地短事务先提交 `ACTIVE`，事务外幂等激活；确定性 4xx 按版本回退，超时保留 `ACTIVE` 支持幂等重试 |
| 换手机号 / 改密 / 注册 | 120~240ms BCrypt（及注册 2 次 Redis `SET`）全程占 DB 连接 | 换号/改密去事务；注册先在事务外完成 BCrypt + 预分配雪花 ID 建 Redis 会话，短事务仅执行 2 条 `INSERT` |
| 13 个商家写接口 | `@Transactional` 首行发只读 HTTP，下游超时 5s 直接占死连接 | 全部在事务外完成 `user-service` 查询与纯内存参数校验，事务内纯本地 DB 读写 |
| 预约建单/取消二次幂等回放 | 在 DB 事务内（且建单套在 Redis 锁内）同步调 `order-service` | 仅返回已有幂等实体，退出 DB 事务与 Redis 锁后再执行远程查单回放 |

---

## 4. 验证结果

- 执行 `mvn -o verify` 全模块离线构建验证：全部 7 个模块 `BUILD SUCCESS`（0 错误）。

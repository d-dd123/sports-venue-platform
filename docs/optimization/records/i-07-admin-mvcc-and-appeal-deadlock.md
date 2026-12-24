# I-07：最后管理员保护 MVCC 竞态与治理申诉 AB-BA 死锁修复

## 1. 解决的问题
1. **最后管理员保护 InnoDB RR MVCC 竞态（`user-service`）**：
   - `AdminUserService.updateUserStatus` 与 `setPlatformAdminRole` 原先均在调用 `roleService.lockActiveRole(PLATFORM_ADMIN)` **之前**先执行普通 `SELECT`（`loadRequiredAccount`），在 MySQL InnoDB 默认 `REPEATABLE READ` 下提前固定了事务的 MVCC ReadView；且随后调用的 `UserRoleMapper.countOtherActiveAccountUsersWithActiveRole` 也是无锁普通快照读。
   - 当系统仅剩管理员 A、B 时，A 停用 B 与 B 停用 A（或互撤权限）并发执行：T1 与 T2 均先拿到 `{A=ACTIVE, B=ACTIVE}` 的 ReadView；T1 拿锁提交后，T2 再拿锁计数时仍读到旧 ReadView（认为 B 仍活跃，返回 `1`），进而把 A 也停用/撤权，导致系统归零（0 名可用管理员）。
2. **治理申诉审批与管理员直接恢复 AB-BA 死锁（`venue-service`）**：
   - `GovernanceAppealService.reviewAppeal` 审批通过时，先锁 `governance_appeal`（`selectByIdForUpdate` + `UPDATE`），再调 `merchantService.updateMerchantStatus` / `venueService.restoreVenue` 锁 `merchant`/`venue`（顺序：`governance_appeal -> merchant/venue`）。
   - 管理员直接恢复商家或场馆时，先 `UPDATE merchant`/`venue`，再经同步同事务 `@EventListener` 触发 `closePendingAppeals` 执行 `UPDATE governance_appeal`（顺序：`merchant/venue -> governance_appeal`）。
   - 两条路径并发操作同一商家或场馆时构成严格 AB-BA 死锁（InnoDB Error 1213），直接报错 503。

## 2. 改造内容
- **最后管理员保护双层加固（`user-service`）**：
  - [AdminUserService.java](../../../user-service/src/main/java/com/sportsvenue/user/admin/service/AdminUserService.java#L113-L133)、[L227-L237](../../../user-service/src/main/java/com/sportsvenue/user/admin/service/AdminUserService.java#L227-L237)：将 `roleService.lockActiveRole(RoleCode.PLATFORM_ADMIN)` 前置为事务内**第一条 SQL**（在 `loadRequiredAccount` 与角色查询之前），使并发事务在创建 ReadView 前即串行排队，唤醒后读到已提交最新快照。
  - [UserRoleMapper.java](../../../user-service/src/main/java/com/sportsvenue/user/role/mapper/UserRoleMapper.java#L64-L82)：`countOtherActiveAccountUsersWithActiveRole` 追加 `FOR SHARE` 强制当前读，防止未来前置查询意外引入旧快照。
- **统一治理申诉与直接恢复的加锁顺序（`venue-service`）**：
  - [MerchantMapper.java](../../../venue-service/src/main/java/com/sportsvenue/venue/merchant/mapper/MerchantMapper.java#L10-L18) 与 [VenueMapper.java](../../../venue-service/src/main/java/com/sportsvenue/venue/venue/mapper/VenueMapper.java#L13-L22) 新增主键 `selectByIdForUpdate`。
  - [GovernanceAppealService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/appeal/service/GovernanceAppealService.java#L301-L355)、[L401-L445](../../../venue-service/src/main/java/com/sportsvenue/venue/appeal/service/GovernanceAppealService.java#L401-L445)：`reviewAppeal` 审批通过时，先非锁读取申诉目标 ID，随后**先锁 `merchant`/`venue`（`selectByIdForUpdate`），再锁 `governance_appeal`（`selectByIdForUpdate`）并二次校验 `PENDING`**，与直接恢复路径统一为严格的 `merchant/venue -> governance_appeal` 偏序；`REJECT` 分支仅锁 `governance_appeal` 单表无环。
  - [MerchantService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/merchant/service/MerchantService.java#L298) 与 [VenueService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/venue/service/VenueService.java#L416)：`updateMerchantStatus` 与 `restoreVenue` 改用 `selectByIdForUpdate` 当前读，确保读取最新已提交版本号与状态。

## 3. 前后并发行为对比

| 并发场景 | 改造前 | 改造后 |
| :--- | :--- | :--- |
| 仅剩 2 名管理员并发互停 / 互撤权限 | 两者均先固定旧 ReadView 且计数无锁，双双通过校验将活跃管理员清零 | 串行抢占 `PLATFORM_ADMIN` 行锁后创建 ReadView + `FOR SHARE` 当前读，后到者必见计数为 0 被 409 拦截 |
| 申诉审批通过与直接恢复并发操作同一商家/场馆 | 锁顺序相反（`appeal->merchant/venue` vs `merchant/venue->appeal`），触发 InnoDB Error 1213 死锁报 503 | 两条路径统一按 `merchant/venue -> governance_appeal` 顺序加锁，彻底无死锁；后到者二次校验状态 cleanly 返 409 冲突 |

## 4. 构建验证
- `mvn -o verify`：全 7 个 Maven 模块均 `BUILD SUCCESS`（无需数据库 DDL 变更）。

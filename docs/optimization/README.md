# 后端问题追踪与优化留痕

- [known-issues.md](known-issues.md)：后端已知问题清单（`I-01` ~ `I-17`，仅列经源码核实的问题与状态）。
- [roadmap.md](roadmap.md)：与 `known-issues.md` 一一对应的解决方案（解决后据实填入）。
- `records/`：按编号记录每个已解决问题的前后效果变化。

## 已完成 / 进行中记录

| 编号       | 主题             |  状态  | 前后核心变化                                                                                                     | 记录                                               |
| :------- | :------------- | :--: | :--------------------------------------------------------------------------------------------------------- | :----------------------------------------------- |
| **I-01** | 数据库二级索引与低效查询优化 | 已解决 | 核心写表全表锁→`range` 行锁；3 处唯一守卫→`const` 点查；14 条定时扫表与分页索引补齐；右前缀/SQL 下推生效（价格规则扫描 `-79%`）且分页限 `<=1000` | [i-01-db-indexes.md](records/i-01-db-indexes.md) |
| **I-02** | 建单/退款回调状态机、4xx 分类与宽限期治理 | 已解决 | 收紧 `OrderServiceClient` 4xx/404 业务码判定；建单与退款回调补齐 CAS 影响行数校验与先改状态再删占片；建单/退款宽限期解耦并提升至 `60s`（保底 `>=30s`） | [i-02-booking-order-consistency.md](records/i-02-booking-order-consistency.md) |
| **I-03** | `BigDecimal` 科学计数法 CPU/OOM DoS 修复 | 已解决 | 金额范围校验前置到 `setScale` 之前并补齐 4 个 DTO 的 `@DecimalMax`；`1e500000` 拒绝耗时从 `165ms`（166万位大整数）降至 `71μs` 零分配 | [i-03-bigdecimal-dos.md](records/i-03-bigdecimal-dos.md) |
| **I-04** | 全局异常处理器补齐 403/4xx 与 500 排障日志 | 已解决 | 新增高优先级 `SecurityApiExceptionHandler` 拦截 `@PreAuthorize` 返 403；补齐 5 类 MVC 4xx（400/404/405/415）；500 补打请求路径与堆栈 | [i-04-exception-handler.md](records/i-04-exception-handler.md) |
| **I-05** | 网关错误边界、`/internal/**` 封堵、统一错误体与 CORS | 已解决 | 收缩 `onErrorResume` 不再吞下游故障；`/internal/**` 改 `WebFilter` 实测返 403；新增 `ErrorWebExceptionHandler` 统一 `ApiResult`；启用 `globalcors` 实测放行本机预检 | [i-05-gateway-error-and-cors.md](records/i-05-gateway-error-and-cors.md) |
| **I-06** | 二次取消补偿去重键与幂等状态滞留修复 | 已解决 | 取消补偿去重键引入 `:v{booking.version}` 防二次取消丢失；幂等收敛覆盖 `PROCESSING` 且禁回退终态；统一 `result_code` 48 字符截断 | [i-06-booking-compensation-idempotency.md](records/i-06-booking-compensation-idempotency.md) |
| **I-07** | 最后管理员 MVCC 竞态与治理申诉 AB-BA 死锁修复 | 已解决 | 管理员停用/撤权前置 `role` 行锁 + `FOR SHARE` 当前读杜绝管理员清零；申诉审批统一先锁 `merchant/venue` 再锁 `governance_appeal` 消除 AB-BA 死锁 | [i-07-admin-mvcc-and-appeal-deadlock.md](records/i-07-admin-mvcc-and-appeal-deadlock.md) |
| **I-08** | 订单冲突防泄露、单号防碰撞与网关授权反查加固 | 已解决 | 4 处冲突兜底不再透传底层 SQL 异常；单号改拼完整雪花 ID（36 字符 ≤40）消除多实例碰撞；网关反查仅 `USER_NOT_FOUND` 返 401，非业务 404/空体走 503 Fail-Closed | [i-08-order-no-and-authz-client.md](records/i-08-order-no-and-authz-client.md) |
| **I-09** | Inbox 间隙锁死锁、Consumer 自动重连、迟到 `OrderPaid` 与 Outbox 加固 | 已解决 | Inbox 改 Insert-First 消灭 Gap Lock 死锁；Consumer 升级 `SmartLifecycle` + 10s 自动重连；发送按 `orderId` 保序且迟到 `OrderPaid` 核实 `REFUNDED` 后跳过不进 DLQ；Outbox 增加 `afterCommit` 异步投递、20 批 drain、超时租约计数转 `DEAD` 与租约 Fencing | [i-09-mq-inbox-outbox.md](records/i-09-mq-inbox-outbox.md) |
| **I-10** | 调度线程池隔离、`DEAD` 队头饥饿与多实例 `SKIP LOCKED` 防重 | 已解决 | 双服务调度池扩至 4 线程并启用优雅停机；5 类 `findStale*` 加唯一索引 `NOT EXISTS` 消除 20 条 `DEAD` 队头阻塞；补偿/关单/Outbox 三大扫描统一升级 MySQL 8 `SKIP LOCKED` + 执行租约 Fencing | [i-10-scheduling-and-dead-starvation.md](records/i-10-scheduling-and-dead-starvation.md) |
| **I-11** | 移除长事务内同步远程 HTTP 与耗时 BCrypt/Redis | 已解决 | 商家审批改为本地短事务先提交 `ACTIVE` + 事务外幂等激活（4xx 版本回退、超时防分裂）；换号/改密去事务，注册移出 BCrypt 与 Redis；13 个商家写接口与 2 处预约幂等回放彻底消除事务内 HTTP | [i-11-transaction-boundaries.md](records/i-11-transaction-boundaries.md) |
| **I-12** | 网关鉴权共享 Redis 授权快照缓存与全写点主动失效 | 已解决 | 网关单 RTT 并发读共享缓存免穿透 `user-service`/MySQL，6 处变更点 `afterCommit` 主动失效 + Lua 防旧版本回填；50 线程实测 TPS `1186.6`→`1775.8/s`（`+49.7%`）、P99 `170ms`→`46ms`（`-72.9%`）、错误率 `0.06%`→`0.00%` | [i-12-gateway-auth-cache.md](records/i-12-gateway-auth-cache.md) |
| **I-13** | 场馆发现、详情与可约规则快照共享 Redis 版本缓存与日期前置拦截 | 已解决 | 消除重复查 `merchant`、入口补齐 UTC±1 日期拦截；`venue:ver`/`venue:list:ver` 版本号 O(1) 主动失效 + 共享规则快照（0 HTTP/0 `venue_db` SQL）与 30s 负缓存；50 线程实测总 TPS `628.9`→`1389.9/s`（`+121.0%`）、可约 P99 `134ms`→`61ms`（`-54.5%`）、0% 错误 | [i-13-venue-availability-cache.md](records/i-13-venue-availability-cache.md) |
| **I-14** | 热点预约抢占链路优化（Redis 已占短缓存 + 四层递进防线） | 已解决 | 新增 `booking:slot:occupied:{courtId}:{epoch}`（存 `ownerUserId`，30s/剩余占用短 TTL + 全 8 处释放 `afterCommit` 主动删除）+ 主键只读快检按需回填 + 锁前拦截首波并发 + 事务优先插 `occupancy_slot`；50 线程实测 TPS `696.8`→`1399.3/s`（`+100.8%`）、P99 `302ms`→`107ms`（`-64.6%`）、严格 1 笔 `200` 零超卖 | [i-14-booking-hotspot.md](records/i-14-booking-hotspot.md) |
| **I-15** | 网关分级限流、代理超时/空闲驱逐、内部连接池与非核心隔离 | 已解决 | 网关新增单 Key Lua 令牌桶限流（认证按 IP `20/40`、交易写按 `X-User-Id` `15/30`，超限返 `429 RATE_LIMITED` + `Retry-After`）与 `2s/10s` 超时及 `30s` 空闲连接驱逐；4 处内部 `RestClient` 升级 JDK 21 `JdkClientHttpRequestFactory`；`UserProfileClient` 拆分 `1s/1.5s` 短超时与 16 并发信号量舱壁 | [i-15-resilience-and-rate-limit.md](records/i-15-resilience-and-rate-limit.md) |
| **I-16** | 默认 Redis 超时补齐与多 Key Lua/操作 Cluster 兼容 | 已解决 | 3 服务基础配置统一补齐 `spring.data.redis.timeout: 2s`；`booking-service` 多片锁与已占缓存加 `{courtId}` Hash Tag；`user-service` 刷新与退出 Lua 收敛为单 Key `auth:session:{sid}` 原子 CAS，彻底兼容 Redis Cluster | [i-16-redis-timeout-and-cluster.md](records/i-16-redis-timeout-and-cluster.md) |
| **I-17** | 历史表定时清理、`X-Request-Id`/MDC 追踪与基础运行/积压指标 | 已解决 | 4 张历史幂等/消息表接入每小时分批有界清理（严禁误删进行中与 `DEAD`）；全链路自动生成/透传 `X-Request-Id` 与 MDC 日志并填充审计 `trace_id`（`ApiResult` 保持不含 `traceId`）；5 服务开放 `/actuator/metrics` 并新增补偿/发件箱/收件箱积压 Gauge 与限流/清理 Counter | [i-17-cleanup-tracing-and-metrics.md](records/i-17-cleanup-tracing-and-metrics.md) |

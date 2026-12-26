<div align="center">

# 星动场 · Sports Venue Platform

**面向消费端、场馆商家与平台管理员的三端协同微服务运动场馆预约与运营平台**

<p>
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white" />
  <img alt="Spring Boot 3.5.3" src="https://img.shields.io/badge/Spring%20Boot-3.5.3-6DB33F?logo=springboot&logoColor=white" />
  <img alt="Spring Cloud 2025.0.0" src="https://img.shields.io/badge/Spring%20Cloud-2025.0.0-6DB33F" />
  <img alt="MySQL 8.0" src="https://img.shields.io/badge/MySQL-8.0-4479A1?logo=mysql&logoColor=white" />
  <img alt="Redis Lua" src="https://img.shields.io/badge/Redis-Lua%20%26%20Cache-DC382D?logo=redis&logoColor=white" />
  <img alt="RocketMQ 5.3.2" src="https://img.shields.io/badge/RocketMQ-5.3.2-D77310" />
  <img alt="Vue 3.5" src="https://img.shields.io/badge/Vue-3.5-4FC08D?logo=vuedotjs&logoColor=white" />
  <img alt="Tailwind CSS 4.3" src="https://img.shields.io/badge/Tailwind%20CSS-4.3-06B6D4?logo=tailwindcss&logoColor=white" />
</p>

<p>
  <a href="#界面预览">界面预览</a> ·
  <a href="#核心能力">核心能力</a> ·
  <a href="#系统架构">系统架构</a> ·
  <a href="#工程亮点与压测实证">工程亮点与压测实证</a> ·
  <a href="#技术栈">技术栈</a> ·
  <a href="#快速启动">快速启动</a> ·
  <a href="#文档与契约">文档与契约</a>
</p>

</div>

---

## 项目简介

**星动场（Sports Venue Platform）** 是一套围绕羽毛球、篮球、足球、网球、乒乓球、游泳、健身等运动场景构建的微服务场馆预约与运营管理系统（v1.0）。后端采用 **Database per Service** 原则拆分为统一网关、`user-service`、`venue-service`、`booking-service`、`order-service` 与共享基础模块 `common`（4 个独立 Schema 共 28 张表、66 个 OpenAPI 契约操作）；前端基于 **Vue 3 + TypeScript + Tailwind CSS v4** 构建消费端、商家工作台与平台管理台三端统一界面。

项目核心聚焦**高并发交易一致性与后端性能演进**：不仅跑通了从场馆发现、连片锁场、幂等建单、15 分钟超时控制、开场前全额退款到 Outbox + RocketMQ 5.x + Inbox + 多状态补偿的分布式事务闭环，还完成了 **17 项有源码与 JMeter 压测数据留痕的深度优化**（详见 [`docs/optimization/`](docs/optimization/README.md)）。

---

## 界面预览

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/images/consumer-home.png" alt="消费端多维场馆检索与发现" />
      <br />
      <sub><strong>消费端 · 多维场馆检索与发现</strong></sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/images/consumer-booking.png" alt="场馆详情与实时二维时段选场" />
      <br />
      <sub><strong>消费端 · 场馆详情与实时二维时段选场</strong></sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/images/merchant-dashboard.png" alt="商家端场馆配置与 7×24 分时定价矩阵" />
      <br />
      <sub><strong>商家端 · 场馆配置与 7×24 分时定价矩阵</strong></sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/images/admin-governance.png" alt="平台端商家审核与运营治理工作台" />
      <br />
      <sub><strong>平台端 · 商家审核与运营治理工作台</strong></sub>
    </td>
  </tr>
</table>

---

## 核心能力

| 角色端 | 核心业务闭环 |
| --- | --- |
| **普通用户端** | 手机号注册/登录、Refresh Token 单次轮换与资料维护；按运动项目/城市/区域/关键词检索场馆，查看未来 **29 天**逐片实时空位与分时价格；支持未来 **7 天**内同场地连续 **1～4 个 60 分钟整片**预约（含 `expectedTotalAmount` 变价保护、单用户最多 **1 笔**活跃待支付预约）；支持 **15 分钟**倒计时模拟支付、未支付取消，以及已确认预约在开场前 **≥ 2 小时**整笔免费取消并全额原路退款 |
| **场馆商家端** | 普通用户在线提交商家入驻（通过后授予 `MERCHANT` 角色并绑定成员授权，不另建商家账号），驳回后支持原申请修改重申；维护场馆、运动项目、自动顺延编码场地、周营业排期/特殊日期与分时价格规则；只读检索归属本商家的历史/实时订单快照；商家停用或场馆强下架时进入只读保护并支持提交整改申诉 |
| **平台管理端** | 全平台用户检索、启停与 `PLATFORM_ADMIN` 角色变更（带最后管理员并发保护与审计日志）；商家入驻审核与启停、场馆审核/强制下架/恢复；统一治理申诉仲裁（审核通过同事务自动恢复目标，直接恢复时自动关闭待审申诉）；全平台多维度只读订单与流水监控 |

---

## 系统架构

### 微服务与存储拓扑

```mermaid
flowchart TD
    Client["Web 前端 (Vue 3 / Vite / Tailwind v4)<br/>消费端 · 商家工作台 · 平台后台"] --> Gateway["gateway-service (:8080)<br/>WebFlux 路由 · WebFilter 封堵 /internal/**<br/>JWT + 共享授权缓存 · Lua 令牌桶限流 · X-Request-Id"]

    Gateway -->|"/api/users/**, /api/auth/**, /api/admin/users/**"| User["user-service (:8081)<br/>账号 · 角色 · 商家成员授权"]
    Gateway -->|"/api/merchants/**, /api/venues/**, /api/admin/appeals/**"| Venue["venue-service (:8082)<br/>商家 · 场馆 · 场地 · 排期 · 定价 · 申诉"]
    Gateway -->|"/api/venues/*/availability, /api/bookings/**"| Booking["booking-service (:8083)<br/>可约计算 · 四层抢单防线 · 预约生命周期"]
    Gateway -->|"/api/orders/**, /api/merchant/orders/**, /api/admin/orders/**"| Order["order-service (:8084)<br/>不可变价格快照 · 模拟支付 · 超时关单 · 退款"]

    Gateway -.->|"缓存未命中回源 /internal/users/{id}/authorization"| User
    Booking -.->|"规则缓存未命中回源 /internal/venues/{id}/booking-rules"| Venue
    Booking -.->|"POST /internal/orders & /refund"| Order
    Venue -.->|"GET/POST merchant-memberships"| User
    Order -.->|"GET membership & 舱壁降级查昵称"| User

    User --> MySQL_U[("sports_venue_user_db<br/>5 张表")]
    Venue --> MySQL_V[("sports_venue_venue_db<br/>9 张表")]
    Booking --> MySQL_B[("sports_venue_booking_db<br/>7 张表")]
    Order --> MySQL_O[("sports_venue_order_db<br/>7 张表")]

    Gateway --> Redis[("Redis (Cluster 兼容)<br/>会话/授权缓存 · 令牌桶限流<br/>场馆版本缓存 · 已占快检 & 互斥锁")]
    User --> Redis
    Venue --> Redis
    Booking --> Redis

    Order -->|"Outbox afterCommit + SKIP LOCKED 投递"| MQ(("RocketMQ 5.x<br/>sports-venue-order-events"))
    MQ -->|"Insert-First Inbox 幂等消费"| Booking
```

> 所有业务服务均严格隔离数据表、不建物理外键、不跨库直查；服务间通信统一通过独立 `X-Service-Key` 鉴权的 `/internal/**` 接口或 RocketMQ 领域事件协作。

### 核心预约、支付与退款交易链路

```mermaid
sequenceDiagram
    autonumber
    actor User as 普通用户
    participant GW as gateway-service
    participant BK as booking-service
    participant RD as Redis (Cache/Lua)
    participant DB_B as booking_db
    participant OD as order-service
    participant MQ as RocketMQ (Outbox/Inbox)

    User->>GW: POST /api/bookings (含 Idempotency-Key)
    GW->>BK: 鉴权缓存 + 令牌桶限流后透传 X-User-*
    BK->>RD: 四层防线：日期拦截 -> 已占快检 -> 用户锁 & {courtId} 多片锁
    RD-->>BK: 放行加锁成功
    BK->>DB_B: 事务优先写 occupancy_slot(主键防重) + booking + booking_slot
    BK->>OD: POST /internal/orders (X-Service-Key + 幂等键)
    alt 建单成功
        OD-->>BK: 返回待支付订单 (15 分钟支付截止)
        BK-->>User: 200 OK (PENDING_PAYMENT)
    else 调用超时 / 结果未知
        BK->>DB_B: 置 ORDER_PENDING 并登记补偿对账任务
        BK-->>User: 202 Accepted (后台定时收敛)
    end

    User->>OD: POST /api/orders/{orderId}/pay
    OD->>OD: 行锁裁决(超时惰性关单) + payment_record + 同事务 message_outbox
    OD-->>User: 200 OK (PAID)
    OD->>MQ: afterCommit 异步投递 / Outbox 兜底 OrderPaid
    MQ->>BK: Insert-First Inbox 去重，置 CONFIRMED

    User->>BK: POST /api/bookings/{bookingId}/cancel (距开场 >= 2 小时)
    BK->>DB_B: 置 CANCEL_PENDING (暂不释放占片)
    BK->>OD: POST /internal/orders/{orderId}/refund
    OD->>OD: 行锁校验 + refund_record + Outbox (OrderRefunded)
    BK-->>User: 202 Accepted (异步收敛后释放场地)
    OD->>MQ: 投递 OrderRefunded
    MQ->>BK: Inbox 幂等置 CANCELLED、删 occupancy_slot 并失效已占缓存
```

### 模块与目录概览

| 模块 / 目录 | 默认端口 | 数据库 | 职责说明 |
| --- | :---: | --- | --- |
| [`common`](common) | — | — | `ApiResult` / `PageResult`、`BusinessException`、Web 全局异常处理、MyBatis-Plus 分页、`X-Request-Id`/MDC 拦截器与网关/内部双安全过滤链自动装配 |
| [`gateway-service`](gateway-service) | `8080` | — | WebFlux 统一路由、`/internal/**` 外部封堵、CORS、JWT + 共享授权缓存校验、Lua 令牌桶分级限流与可信上下文透传 |
| [`user-service`](user-service) | `8081` | `sports_venue_user_db` | 注册/登录/单 Key CAS 刷新轮换与退出、资料维护、平台用户与管理员管控、`merchant_membership` 授权与授权快照缓存维护 |
| [`venue-service`](venue-service) | `8082` | `sports_venue_venue_db` | 商家入驻审核、场馆/场地/排期/特殊日期/分时定价、场馆发现、版本号共享缓存与 `governance_appeal` 统一治理申诉 |
| [`booking-service`](booking-service) | `8083` | `sports_venue_booking_db` | 29 天可约计算、四层热点抢单防线、7 天预约建单与支付后取消退款、RocketMQ Inbox 消费、多状态补偿与历史表清理 |
| [`order-service`](order-service) | `8084` | `sports_venue_order_db` | 内部幂等建单与逐片价格快照、模拟支付与超时惰性关单、全额退款、Outbox 租约投递与三端订单只读查询 |
| [`frontend`](frontend) | `5173` | — | Vue 3 + TypeScript + Tailwind CSS v4 消费端、商家工作台与平台管理台前端工程 |
| [`database`](database) / [`docs`](docs) / [`perf`](perf) | — | — | 4 套分库基准 DDL 与索引迁移脚本 / 需求、架构、HTML 交互流程图与 17 项优化记录 / JMeter 5.x 基准测试计划 |

---

## 工程亮点与压测实证

### 核心工程设计

1. **双层网关鉴权、共享缓存与分级限流**（`I-05` / `I-12` / `I-15` / `I-16`）
   - HS256 JWT（30 分钟）配合 7 天 Refresh Token，刷新与退出收敛为仅操作 `auth:session:{sid}` 的单 Key Lua CAS（天然兼容 Redis Cluster）；
   - 网关通过 `Mono.zip` 单 RTT 并发读会话与共享授权快照 `auth:user:{userId}`，6 处权限/改密/停用变更点在事务 `afterCommit` 主动失效，Lua `putIfNewer` 防止旧版本快照回填覆盖；
   - 网关内置单 Key Lua 令牌桶限流（认证高开销组按 IP `20/40`、交易写组按 `X-User-Id` `15/30`，超限返 `429 RATE_LIMITED` + `Retry-After`）。

2. **热点预约四层递进防超卖与限单守卫**（`I-14` / `I-16`）
   - **四层防线**：入口 0 I/O UTC±1 日期拦截 → Redis 已占短缓存（`booking:slot:occupied:{courtId}:{epoch}` 存 `ownerUserId`，非本人冲突 0 SQL 拒绝，全 8 处释放 `afterCommit` 主动失效）→ MySQL 聚簇主键只读快检按需回填 → `{courtId}` Hash Tag 多片锁 + 用户互斥锁 → 事务内优先插 `occupancy_slot(court_id, slot_start_at_utc)` 联合主键；
   - `booking` 表通过虚拟生成列 `active_unpaid_user_guard` 唯一索引兜底“单用户最多 1 笔活跃未支付预约”，杜绝并发击穿。

3. **资金级幂等与 Outbox / Inbox 最终一致性闭环**（`I-02` / `I-06` / `I-09` / `I-10`）
   - 支付与关单在 `orders` 行锁内裁决，超时触发惰性关单并记录 `LATE` 支付尝试，禁止迟到支付重新激活已关闭订单；`payment_record` / `refund_record` 均以 `successful_order_guard` 唯一索引 + 请求体 SHA-256 摘要防重扣/重退；
   - `message_outbox` 采用 `afterCommit` 异步即时投递 + MySQL 8 `SKIP LOCKED` 租约抢占与 Fencing；`message_inbox` 改用 Insert-First 消除 InnoDB 间隙锁死锁；RocketMQ Consumer 采用 `SmartLifecycle` + 10s 自动重连，同步超时返回 `202 Accepted` 由多状态补偿任务收敛。

4. **版本号共享缓存、连接池治理与舱壁隔离**（`I-11` / `I-13` / `I-15`）
   - 场馆发现、详情与预约规则快照通过 `venue:ver:{venueId}` / `venue:list:ver` 实现 O(1) 逻辑失效与 30s 负缓存，`booking-service` 直接共享读取规则快照（命中时 0 HTTP、0 `venue_db` SQL）；
   - 全面剥离数据库长事务内的远程 HTTP 与 BCrypt 计算；4 处内部 `RestClient` 升级 JDK 21 `JdkClientHttpRequestFactory` 连接池，非核心用户昵称补全拆分 `1s/1.5s` 短超时 + 16 并发信号量舱壁降级。

5. **全链路追踪、指标暴露与运维自洁**（`I-01` / `I-07` / `I-17`）
   - 网关与 `common` 自动装配 `X-Request-Id` / MDC 全链路日志追踪并填充审计表 `trace_id`（`ApiResult` 保持不含 `traceId`）；
   - 5 个服务统一开放 `/actuator/metrics`，新增补偿/发件箱/收件箱积压 Gauge 与限流/清理 Counter；4 张历史幂等与消息表每小时按 `500 × 20` 有界分批清理（严格保留进行中与 `DEAD` 记录）。

### JMeter 50 线程基准实测对比（改造前 vs 改造后）

| 优化编号 | 压测场景（JMeter 50 线程 Keep-Alive） | 吞吐量（TPS） | 延迟变化（P99） | 正确性与错误率 | 详细报告 |
| :---: | --- | :---: | :---: | :---: | :---: |
| **I-12** | 网关鉴权缓存（`GET /api/users/me`，20s） | `1,186.6` → **`1,775.8 req/s`**（`+49.7%`） | `170 ms` → **`46 ms`**（`-72.9%`） | 错误率 `0.06%` → **`0.00%`**，改密即时失效 | [查看记录](docs/optimization/records/i-12-gateway-auth-cache.md) |
| **I-13** | 读热点版本缓存（50% 可约 + 25% 详情 + 25% 列表，20s） | `628.9` → **`1,389.9 req/s`**（`+121.0%`） | 可约 `134 ms` → **`61 ms`**（`-54.5%`） | 全程 **`0.00%`** 错误，命中零跨服务 HTTP | [查看记录](docs/optimization/records/i-13-venue-availability-cache.md) |
| **I-14** | 热点同片抢单防超卖（同场地同时间片争抢，15s） | `696.8` → **`1,399.3 req/s`**（`+100.8%`） | `302 ms` → **`107 ms`**（`-64.6%`） | 严格 **`200=1`** 零超卖、`409=20,487`、**`0.00%`** 错误 | [查看记录](docs/optimization/records/i-14-booking-hotspot.md) |

> 完整 17 项源码级问题排查、锁/索引/事务边界与防死锁改造记录见 [**后端问题追踪与优化总览（I-01 ～ I-17）**](docs/optimization/README.md)。

---

## 技术栈

| 分层 | 核心技术 / 组件 | 版本与说明 |
| --- | --- | --- |
| **后端框架** | Java / Spring Boot / Spring Cloud | Java 21 / Spring Boot 3.5.3 / Spring Cloud 2025.0.0 |
| **网关与通信** | Spring Cloud Gateway / JDK 21 HttpClient | WebFlux 响应式网关、WebFilter `/internal/**` 封堵、`JdkClientHttpRequestFactory` |
| **持久层** | MySQL / MyBatis-Plus | MySQL 8.0.16+（`CHECK` 约束、生成列唯一守卫、`SKIP LOCKED`）/ MyBatis-Plus 3.5.12 |
| **缓存与锁** | Redis + Lua | 会话与授权缓存、版本号逻辑失效、令牌桶限流、Cluster 兼容多片锁与已占快检 |
| **消息队列** | Apache RocketMQ | `rocketmq-client` 5.3.2（本地事务 Outbox + Insert-First Inbox + 自动重连） |
| **安全与观测** | Spring Security / JJWT / Actuator | JJWT 0.12.6（HS256）、BCrypt（cost 10）、`X-Request-Id`/MDC、Micrometer 积压指标 |
| **前端工程** | Vue 3 / TypeScript / Vite / Tailwind CSS | Vue 3.5 / TypeScript ~5.8 / Vite 6.2 / Pinia 3 / Tailwind CSS 4.3 / Lucide / Axios 1.8 |
| **压测工具** | Apache JMeter | JMeter 5.x（`perf/jmx/` 专项基准测试计划） |

---

## 快速启动

### 1. 环境要求

- **JDK 21**、**Maven 3.9+**、**Node.js 20+**
- **MySQL 8.0.16+**、**Redis**（默认 `127.0.0.1:6379`）
- **Apache RocketMQ 5.x**（NameServer `localhost:9876`，并预先创建 Topic `sports-venue-order-events`）

### 2. 初始化 4 个独立数据库

在项目根目录按顺序执行建库脚本（详参 [database/README.md](database/README.md)）：

```powershell
mysql --default-character-set=utf8mb4 -u root -p < database\user-service.sql
mysql --default-character-set=utf8mb4 -u root -p < database\venue-service.sql
mysql --default-character-set=utf8mb4 -u root -p < database\booking-service.sql
mysql --default-character-set=utf8mb4 -u root -p < database\order-service.sql
```

### 3. 准备各服务本机配置（`application-local.yaml`）

各服务默认激活 `spring.profiles.active: local`，`application-local.yaml` 已被 `.gitignore` 忽略，请在各服务 `src/main/resources/` 下自行创建（**切勿提交真实密钥**）。启动校验强制要求：

- `security.gateway.gateway-key`：全服务一致，长度 **≥ 32 字节**
- `security.internal.service-key`：全服务一致，长度 **≥ 32 字节**
- `security.jwt.secret-base64`：`gateway-service` 与 `user-service` 一致，Base64 解码后 **≥ 32 字节**

<details>
<summary>点击展开 5 个服务最小 application-local.yaml 配置模板</summary>

1. `gateway-service/src/main/resources/application-local.yaml`（依赖 Redis）：
```yaml
spring:
  data:
    redis:
      host: 127.0.0.1
      port: 6379
      password: <your-redis-password-or-empty>

security:
  jwt:
    secret-base64: <base64-encoded-32bytes-jwt-secret>
  gateway:
    gateway-key: <at-least-32-chars-gateway-shared-secret>
  internal:
    service-key: <at-least-32-chars-internal-service-secret>
```

2. `user-service/src/main/resources/application-local.yaml`（依赖 MySQL + Redis）：
```yaml
spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/sports_venue_user_db?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC
    username: <your-mysql-user>
    password: <your-mysql-password>
  data:
    redis:
      host: 127.0.0.1
      port: 6379
      password: <your-redis-password-or-empty>

security:
  jwt:
    secret-base64: <base64-encoded-32bytes-jwt-secret>
  gateway:
    gateway-key: <at-least-32-chars-gateway-shared-secret>
  internal:
    service-key: <at-least-32-chars-internal-service-secret>

# 可选：首次启动库内无管理员时幂等创建首个 PLATFORM_ADMIN（用完可改回 false）
bootstrap:
  admin:
    enabled: false
    phone: 13800000000
    password: <initial-admin-password-min-8-chars>
    nickname: 平台管理员
```

3. `venue-service` 与 `booking-service` 的 `src/main/resources/application-local.yaml`（均依赖 MySQL + Redis）：
```yaml
spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/<sports_venue_venue_db|sports_venue_booking_db>?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC
    username: <your-mysql-user>
    password: <your-mysql-password>
  data:
    redis:
      host: 127.0.0.1
      port: 6379
      password: <your-redis-password-or-empty>

security:
  gateway:
    gateway-key: <at-least-32-chars-gateway-shared-secret>
  internal:
    service-key: <at-least-32-chars-internal-service-secret>
```

4. `order-service/src/main/resources/application-local.yaml`（仅依赖 MySQL，不使用 Redis）：
```yaml
spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/sports_venue_order_db?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC
    username: <your-mysql-user>
    password: <your-mysql-password>

security:
  gateway:
    gateway-key: <at-least-32-chars-gateway-shared-secret>
  internal:
    service-key: <at-least-32-chars-internal-service-secret>
```

</details>

### 4. 编译并启动前后端

```powershell
# 1. 全模块编译打包校验（7 个 Maven 模块）
mvn clean verify

# 2. 依次启动 5 个后端服务（IDE 启动各服务 Application 主类即可）
# user-service (:8081) -> venue-service (:8082) -> order-service (:8084) -> booking-service (:8083) -> gateway-service (:8080)

# 3. 启动前端开发服务器（默认代理 /api/** 至 http://localhost:8080）
cd frontend
Copy-Item .env.example .env.development.local
npm install
npm run dev
```

启动后访问 `http://localhost:5173`。

---

## 文档与契约

- **核心设计与交互流程图**：
  - [文档总览导航](docs/README.md) · [v1.0 需求文档](docs/requirements/01-项目需求与功能.md) · [核心架构与交易协作](docs/design/01-核心架构与交易协作.md) · [数据模型与表设计](docs/design/02-核心数据模型与表设计.md)
  - 离线交互式 HTML 流程图：[核心预约与订单全链路](docs/design/diagrams/booking-order-lifecycle-flow.html) 与 [认证流程目录（注册/登录/鉴权/刷新/退出）](docs/design/diagrams/)
- **OpenAPI 3.1 接口契约（可直接导入 Apifox / Swagger，共 66 个操作）**：
  - [user-service（16）](user-service/src/main/resources/static/openapi/user-service-v1.yaml) · [venue-service（34）](venue-service/src/main/resources/static/openapi/venue-service-v1.yaml) · [booking-service（5）](booking-service/src/main/resources/static/openapi/booking-service-v1.yaml) · [order-service（11）](order-service/src/main/resources/static/openapi/order-service-v1.yaml)
- **优化留痕与压测基准**：
  - [后端 17 项问题台账与改造记录（I-01 ～ I-17）](docs/optimization/README.md) · [已知问题明细](docs/optimization/known-issues.md) · [JMeter 压测脚本说明（`perf/jmx/`）](perf/README.md)
- **验证说明**：后端通过 `mvn clean verify` 全模块构建校验，前端通过 `npm run type-check && npm run build` 校验，核心并发与读热点场景通过 `perf/jmx/` 3 份 JMeter 基准测试验证（当前仓库暂未内置自动化单元测试文件）。

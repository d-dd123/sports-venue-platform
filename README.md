# 星动场 · 运动场馆预约与运营管理系统

<p align="center">
  <strong>面向运动爱好者、场馆商家与平台管理员的三端协同运动场馆发现、在线预约与交易闭环平台</strong>
</p>

<p align="center">
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-orange?logo=openjdk&logoColor=white" />
  <img alt="Spring Boot 3.5.3" src="https://img.shields.io/badge/Spring%20Boot-3.5.3-6DB33F?logo=springboot&logoColor=white" />
  <img alt="Spring Cloud 2025.0.0" src="https://img.shields.io/badge/Spring%20Cloud-2025.0.0-6DB33F" />
  <img alt="Vue 3.5" src="https://img.shields.io/badge/Vue-3.5-4FC08D?logo=vuedotjs&logoColor=white" />
  <img alt="MySQL 8" src="https://img.shields.io/badge/MySQL-8.0-4479A1?logo=mysql&logoColor=white" />
  <img alt="Redis" src="https://img.shields.io/badge/Redis-Lua%20Lock-DC382D?logo=redis&logoColor=white" />
  <img alt="RocketMQ 5.3.2" src="https://img.shields.io/badge/RocketMQ-5.3.2-D77310" />
</p>

---

## 一、项目简介

**星动场（Sports Venue Platform）** 是一套围绕羽毛球、篮球、足球、网球、乒乓球、游泳、健身等常见运动场景构建的微服务场馆预约与运营管理系统（v1.0）。系统严格遵循微服务数据隔离原则，拆分为统一网关、`user-service`、`venue-service`、`booking-service`、`order-service` 与共享基础模块 `common`，前端基于 Vue 3 + TypeScript + Element Plus 构建了面向消费端、商家工作台与平台管理后台的三端统一产品界面。

项目核心聚焦**分布式交易一致性与高并发控制**：完整落地了从场馆发现、多时间片锁定、幂等建单、15 分钟支付超时控制、支付后全额退款，到基于本地事务发件箱（Outbox）+ RocketMQ 5.x + 收件箱幂等消费（Inbox）+ 定时对账补偿的跨服务最终一致性闭环。

---

## 二、核心功能

### 1. 普通用户端（消费与个人中心）

- **账号与会话管理**：手机号注册/登录、退出当前设备会话、Refresh Token 单次轮换、个人资料/昵称/手机号/密码维护。
- **场馆发现与实时可约查询**：按运动类型、城市、区域、关键词分页检索营业中场馆；查看场馆详情、场地列表、营业时间及未来 **29 天** 逐片可预约状态与价格。
- **在线预约（未来 7 天）**：支持同一场地、同一营业日内连续 **1～4 个 60 分钟整点时间片**预约，带 `expectedTotalAmount` 变价保护，单用户同时最多持有 **1 笔**活跃待支付预约。
- **订单支付与退改闭环**：支持 15 分钟内模拟支付与主动取消未支付订单；已支付且已确认的预约在场馆当地时间**开始前至少 2 小时**支持整笔免费取消与全额原路退款。

### 2. 场馆商家端（合作经营与申诉）

- **入驻与驳回重申**：普通用户在线提交商家入驻申请（审核通过后授予 `MERCHANT` 角色并绑定成员关系，不另建商家账号）；驳回后支持修改原申请资料重新提交。
- **场馆与多维度经营配置**：维护场馆资料与运动项目类型、自动顺延编码的场地管理、周一至周日及特殊节假日营业排期、按运动项目或具体场地的分时价格规则。
- **订单查看**：分页检索与只读查看归属于本商家的全部历史及实时订单（含下单用户昵称、时段价格快照、支付与退款记录）。
- **治理态只读保护与整改申诉**：商家主体被停用时全局切换只读模式并展示停用原因；场馆被平台强制下架时展示具体下架原因；支持提交主体恢复或场馆整改申诉并跟踪完整申诉历史。

### 3. 平台管理端（审核监管与治理）

- **用户与权限管控**：检索全平台账号、停用/启用账号、修改昵称，以及安全授予/撤销 `PLATFORM_ADMIN` 角色（带审计日志与最后一名活跃管理员保护）。
- **商家与场馆全生命周期监管**：审核商家入驻申请、启停商家主体；审核场馆资料、强制下架违规场馆或恢复上线（自动关联审计日志）。
- **统一治理申诉审核**：集中审核商家停用申诉与场馆强下架整改申诉；审核通过后同事务自动恢复商家为 `ACTIVE` 或场馆为 `OFFLINE`；平台直接恢复目标时同步自动关闭待审申诉。
- **全平台订单只读检索**：按订单号、状态、用户、商家、场馆与日期多维检索全平台订单详情。

---

## 三、技术栈

| 分层 | 核心技术 / 组件 | 版本 / 说明 |
| --- | --- | --- |
| **后端基础** | Java / Spring Boot / Spring Cloud | Java 21 / Spring Boot 3.5.3 / Spring Cloud 2025.0.0 |
| **API 网关** | Spring Cloud Gateway（WebFlux） | 统一路由、`/internal/**` 外部封堵、全局鉴权与防伪造头清洗 |
| **持久层** | MySQL / MyBatis-Plus | MySQL 8.0+（`CHECK` 约束与生成列唯一索引）/ MyBatis-Plus 3.5.12 |
| **缓存与锁** | Redis + Lua | 会话存储、Refresh Token 原子轮换、用户互斥与多时间片分布式锁 |
| **消息中间件** | Apache RocketMQ | `rocketmq-client` 5.3.2（Outbox + Inbox + 定时对账补偿） |
| **安全认证** | Spring Security + JJWT + BCrypt | JJWT 0.12.6（HS256）、BCrypt（cost 10）、`X-Gateway-Key` / `X-Service-Key` |
| **前端技术** | Vue 3 / TypeScript / Vite / Element Plus | Vue 3.5 / TypeScript ~5.8 / Vite 6.2 / Pinia 3 / Element Plus 2.9 / Axios 1.8 |
| **并发与压测** | Apache JMeter | 5.6.3（集合点并发抢占、防击穿、幂等与支付/退款竞态回归套件） |

---

## 四、系统架构与交易闭环

### 1. 微服务与存储拓扑

```mermaid
flowchart TD
    Client["Web 前端 (Vue 3 / Vite)<br/>消费端 · 商家工作台 · 平台后台"] --> Gateway["gateway-service (:8080)<br/>WebFlux 路由 · 封堵 /internal/**<br/>JWT 验签 · Redis 会话 & 权威授权校验"]

    Gateway -->|"/api/users/**, /api/auth/**, /api/admin/users/**"| User["user-service (:8081)<br/>账号 · 角色 · 商家成员授权"]
    Gateway -->|"/api/merchants/**, /api/venues/**, /api/admin/appeals/** 等"| Venue["venue-service (:8082)<br/>商家 · 场馆 · 场地 · 排期 · 定价 · 申诉"]
    Gateway -->|"/api/venues/*/availability, /api/bookings/**"| Booking["booking-service (:8083)<br/>可约时间片 · 占片锁 · 预约生命周期"]
    Gateway -->|"/api/orders/**, /api/merchant/orders/**, /api/admin/orders/**"| Order["order-service (:8084)<br/>订单快照 · 模拟支付 · 超时关单 · 退款"]

    Gateway -.->|"GET /internal/users/{id}/authorization (X-Service-Key)"| User
    Booking -.->|"GET /internal/venues/{id}/booking-rules"| Venue
    Booking -.->|"POST /internal/orders & /refund"| Order
    Venue -.->|"GET/POST merchant-memberships"| User
    Order -.->|"GET membership & POST nicknames"| User

    User --> MySQL_U[("sports_venue_user_db")]
    Venue --> MySQL_V[("sports_venue_venue_db")]
    Booking --> MySQL_B[("sports_venue_booking_db")]
    Order --> MySQL_O[("sports_venue_order_db")]

    Gateway --> Redis[("Redis<br/>auth:session · auth:refresh")]
    User --> Redis
    Booking --> Redis

    Order -->|"OrderPaid / OrderClosed / OrderRefunded"| MQ(("RocketMQ 5.x<br/>sports-venue-order-events"))
    MQ -->|"Inbox 幂等消费"| Booking
```

> 所有业务服务均严格遵循 **Database per Service** 原则：4 个服务独享各自的 MySQL Schema，不建物理外键、不跨库直查对方数据表；跨服务读写全部通过 `X-Service-Key` 保护的 `/internal/**` 接口或 RocketMQ 领域事件完成。

### 2. 核心预约、支付与退款交易链路

```mermaid
sequenceDiagram
    autonumber
    actor User as 普通用户
    participant GW as gateway-service
    participant BK as booking-service
    participant RD as Redis (Lua)
    participant DB_B as booking_db
    participant OD as order-service
    participant MQ as RocketMQ (Outbox/Inbox)

    User->>GW: POST /api/bookings (含 Idempotency-Key)
    GW->>BK: 透传 X-User-* 上下文
    BK->>RD: 用户互斥锁 + 多片原子锁
    RD-->>BK: 加锁成功
    BK->>DB_B: 事务写入 booking + booking_slot + occupancy_slot (主键防重)
    BK->>OD: POST /internal/orders (X-Service-Key + 幂等键)
    alt 建单成功
        OD-->>BK: 返回待支付订单 (15 分钟支付截止)
        BK-->>User: 200 OK (PENDING_PAYMENT)
    else 调用超时 / 结果未知
        BK->>DB_B: 置 ORDER_PENDING 并登记对账任务
        BK-->>User: 202 Accepted (后台自动收敛)
    end

    User->>OD: POST /api/orders/{orderId}/pay
    OD->>OD: 行锁校验 + 幂等校验 + 写入 payment_record & message_outbox (OrderPaid)
    OD-->>User: 200 OK (PAID)
    OD->>MQ: Outbox 定时租约投递 OrderPaid
    MQ->>BK: Consumer + message_inbox 去重后将预约置为 CONFIRMED

    User->>BK: POST /api/bookings/{bookingId}/cancel (距开场 >= 2 小时)
    BK->>DB_B: 置 CANCEL_PENDING (暂不释放占片)
    BK->>OD: POST /internal/orders/{orderId}/refund
    OD->>OD: 行锁校验 + 写入 refund_record & Outbox (OrderRefunded)
    OD-->>BK: 返回退款结果
    BK-->>User: 202 Accepted (退款收敛后自动释放场地)
    OD->>MQ: Outbox 投递 OrderRefunded
    MQ->>BK: Inbox 幂等消费，置 CANCELLED 并删除 occupancy_slot
```

---

## 五、微服务与模块说明

| 模块 | 默认端口 | 对应数据库 | 核心职责 |
| --- | --- | --- | --- |
| [common](common) | — | — | 统一响应 `ApiResult` / `PageResult`、`BusinessException`、MyBatis-Plus 分页与 Web 异常自动装配，以及 `common.auth` 网关头/内部密钥双安全过滤链自动装配 |
| [gateway-service](gateway-service) | `8080` | — | Spring Cloud Gateway 统一入口，路由分发、封堵外部 `/internal/**` 访问、JWT 验签、Redis 会话校验与实时用户权威状态核对 |
| [user-service](user-service) | `8081` | `sports_venue_user_db` | 账号注册/登录/刷新/退出、资料维护、管理员账号与角色管控、`merchant_membership` 授权及内部授权/批量昵称查询 |
| [venue-service](venue-service) | `8082` | `sports_venue_venue_db` | 商家入驻与审核、场馆/场地/排期/特殊日期/分时定价、场馆发现、平台监管及统一 `governance_appeal` 治理申诉与审计日志 |
| [booking-service](booking-service) | `8083` | `sports_venue_booking_db` | 未来 29 天可约时间片实时计算、Redis/Lua 双锁与 `occupancy_slot` 占片、7 天预约创建、支付后取消退款发起、Inbox 消费与对账补偿 |
| [order-service](order-service) | `8084` | `sports_venue_order_db` | 内部幂等建单与逐片不可变价格快照、模拟支付与防超时迟到激活、未支付取消、全额退款、Outbox 定时投递与三端订单只读查询 |
| [frontend](frontend) | `5173` | — | 基于 Vue 3 + TypeScript + Element Plus 的消费端、商家工作台与平台管理后台前端工程 |
| [perf](perf) | — | — | 独立的性能测试与并发正确性回归套件（SQL 造数与清理、PowerShell 自动化脚本、11 份 JMeter `.jmx` 用例） |

---

## 六、核心技术亮点

1. **双层网关鉴权与会话实时失效控制**
   - 访问令牌采用 HS256 JWT（30 分钟有效），刷新令牌有效期 7 天且 Redis 仅保存 SHA-256 摘要，通过 Lua 脚本实现单次原子轮换。
   - 网关不仅校验 JWT 签名和 Redis `auth:session:{sid}`，还会向 `user-service` 实时核对权威账号状态、全局角色与 `token_version`；修改密码、更换手机号、停用账号或变更角色时递增 `token_version`，使旧令牌立即失效。
   - 外部统一封堵 `/internal/**`，微服务内部通信通过独立 `X-Service-Key` 与网关 `X-Gateway-Key` 隔离校验。

2. **多维度防超卖与并发限单保护**
   - **前置削峰 + 数据库终局裁决**：下单时先通过 Redis + Lua 脚本依次获取用户级互斥锁（`booking:user:lock:{userId}`）与连续时间片锁（`booking:slot:lock:{courtId}:{epoch}`），随后在本地事务内写入 `occupancy_slot`（以 `(court_id, slot_start_at_utc)` 为联合主键彻底杜绝重叠占片）。
   - **虚拟生成列防并发击穿**：`booking` 表通过虚拟生成列 `active_unpaid_user_guard`（仅 `CREATING / ORDER_PENDING / PENDING_PAYMENT` 状态非空）配合唯一索引 `uk_booking_active_unpaid_user`，防止同一用户高并发下单绕过“最多 1 笔活跃未支付预约”限制。

3. **支付与退款资金级唯一守卫**
   - 支付与关单均在 `orders` 行锁事务内裁决：若已过 `payment_deadline` 则执行惰性关单（`CLOSED / TIMEOUT`）并记录 `LATE` 支付尝试，严禁迟到支付重新激活已关闭订单。
   - `payment_record` 与 `refund_record` 均使用 nullable `successful_order_guard` 唯一索引配合请求级 `Idempotency-Key` SHA-256 摘要校验，保证每笔订单最多只成功扣款一次、全额退款一次。

4. **Outbox + RocketMQ 5.x + Inbox + 四重对账补偿**
   - `order-service` 将订单状态变更与领域事件（`OrderPaid` / `OrderClosed` / `OrderRefunded`）写入同事务 `message_outbox`，由 `OrderOutboxRelayService` 通过租约抢占投递至 RocketMQ 5.x 并按指数退避重试。
   - `booking-service` 通过 `OrderEventRocketMqConsumer` + `message_inbox` 联合主键实现幂等消费；同步建单/退款超时则返回 `202 Accepted` 并由 `BookingCompensationService` 结合定时扫描完成 `ORDER_PENDING` / `PENDING_PAYMENT` / `CONFIRMING` / `RELEASING` / `CANCEL_PENDING` 状态收敛。

5. **统一治理申诉模型与事件驱动自动闭环**
   - `governance_appeal` 通过虚拟列 `pending_target_guard` 约束同一商家或场馆同时最多存在 1 条待审申诉，管理员审核使用 `FOR UPDATE` 行锁防并发重复审核。
   - 申诉通过与管理员直接恢复通过 Spring 领域事件（`MerchantRestoredEvent` / `VenueRestoredEvent`）同事务联动，自动恢复目标状态或关闭历史待审申诉。

---

## 七、本地运行教程

### 1. 环境准备

- **JDK 21**、**Maven 3.9+**
- **MySQL 8.0.16+**（确保 `CHECK` 约束与虚拟生成列正常生效）
- **Redis**（默认 `localhost:6379`）
- **Apache RocketMQ 5.x**（NameServer `localhost:9876`，并创建 Topic `sports-venue-order-events`，供订单事件异步收敛）
- **Node.js 20+** 与 npm（用于构建和运行前端）

### 2. 初始化数据库

按顺序在本地 MySQL 执行 4 个服务建库脚本（详细说明见 [database/README.md](database/README.md)）：

```powershell
mysql --default-character-set=utf8mb4 -u root -p < database\user-service.sql
mysql --default-character-set=utf8mb4 -u root -p < database\venue-service.sql
mysql --default-character-set=utf8mb4 -u root -p < database\booking-service.sql
mysql --default-character-set=utf8mb4 -u root -p < database\order-service.sql
```

### 3. 配置各服务本机密钥与连接（`application-local.yaml`）

各服务默认激活 `spring.profiles.active: local`，而 `application-local.yaml` 已被 `.gitignore` 忽略。启动前请在对应模块的 `src/main/resources/application-local.yaml` 中自行准备本地配置（**切勿提交到仓库**）。

关键安全约束（启动校验强制要求）：
- `security.gateway.gateway-key`：所有微服务与网关保持一致，长度 **≥ 32 个 UTF-8 字节**。
- `security.internal.service-key`：所有微服务与网关保持一致，长度 **≥ 32 个 UTF-8 字节**。
- `security.jwt.secret-base64`：`gateway-service` 与 `user-service` 保持一致，为解码后 **≥ 32 字节**的 Base64 字符串。

<details>
<summary>点击展开各模块 application-local.yaml 最小配置示例（占位符）</summary>

1. `gateway-service/src/main/resources/application-local.yaml`：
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

2. `user-service/src/main/resources/application-local.yaml`：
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

# 可选：首次启动若库内无平台管理员，启用后将幂等创建首个 PLATFORM_ADMIN（用完可关闭）
bootstrap:
  admin:
    enabled: false
    phone: 13800000000
    password: <initial-admin-password-min-8-chars>
    nickname: 平台管理员
```

3. `venue-service/src/main/resources/application-local.yaml` 与 `order-service/src/main/resources/application-local.yaml`：
```yaml
spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/<sports_venue_venue_db|sports_venue_order_db>?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC
    username: <your-mysql-user>
    password: <your-mysql-password>

security:
  gateway:
    gateway-key: <at-least-32-chars-gateway-shared-secret>
  internal:
    service-key: <at-least-32-chars-internal-service-secret>
```

4. `booking-service/src/main/resources/application-local.yaml`：
```yaml
spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/sports_venue_booking_db?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC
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

</details>

### 4. 编译与启动后端服务

```powershell
# 全模块编译打包（推荐先验证构建）
mvn clean verify

# 分别启动以下 5 个可运行服务（或在 IDE 中依次启动主类）
# 1. user-service (8081)
# 2. venue-service (8082)
# 3. order-service (8084)
# 4. booking-service (8083)
# 5. gateway-service (8080)
```

### 5. 启动前端应用

```powershell
cd frontend
Copy-Item .env.example .env.development.local
npm install
npm run dev
```

启动后访问 `http://localhost:5173`，开发服务器会自动将 `/api/**` 请求代理到 `VITE_API_PROXY_TARGET`（默认 `http://localhost:8080` 网关）。

---

## 八、API 文档与设计文档入口

- **OpenAPI 3.1 接口契约（可直接导入 Apifox / Swagger）**：
  - [user-service OpenAPI 契约](user-service/src/main/resources/static/openapi/user-service-v1.yaml)
  - [venue-service OpenAPI 契约](venue-service/src/main/resources/static/openapi/venue-service-v1.yaml)
  - [booking-service OpenAPI 契约](booking-service/src/main/resources/static/openapi/booking-service-v1.yaml)
  - [order-service OpenAPI 契约](order-service/src/main/resources/static/openapi/order-service-v1.yaml)
- **需求、架构与数据模型文档**：
  - [文档总览导航](docs/README.md)
  - [项目需求文档（v1.0）](docs/requirements/01-项目需求与功能.md)
  - [核心架构与交易协作](docs/design/01-核心架构与交易协作.md)
  - [核心数据模型与表设计](docs/design/02-核心数据模型与表设计.md)
  - [核心预约与订单交易全链路交互图（HTML）](docs/design/diagrams/booking-order-lifecycle-flow.html) 与 [认证交互流程图目录](docs/design/diagrams/)

---

## 九、测试与并发验证说明

> 说明：当前仓库**尚未包含自动化单元测试文件**（各模块 `src/test` 为空）；验证主要通过全模块构建检查、前端类型检查以及基于 Apache JMeter 5.6.3 的并发正确性实测完成。

### 1. 构建与静态检查

```powershell
# 后端全 7 个 Maven 模块编译与打包校验
mvn -o clean verify

# 前端 TypeScript 类型检查与 Vite 生产构建
cd frontend
npm run type-check
npm run build
```

### 2. JMeter 并发正确性与压测套件（`perf/`）

项目内置独立的压测工具链与 11 份可导入 JMeter 的测试计划（详见 [perf/README.md](perf/README.md)），支持一键初始化 300 个测试账号/标准场馆与 20 片场地、批量登录导出 Token CSV，以及顺序执行并发竞态验证并自动核对 MySQL 状态：

```powershell
# 1. 初始化压测用户/商家/场馆并生成测试 CSV
powershell -ExecutionPolicy Bypass -File perf\scripts\prepare-perf-env.ps1

# 2. 一键运行全部 8 组并发正确性测试并核对 MySQL 最终一致性
powershell -ExecutionPolicy Bypass -File perf\scripts\run-concurrency-suite.ps1
```

已在本机环境通过 `run-concurrency-suite.ps1` 完成以下 **8 组并发正确性验证**（注：极限 QPS/延迟压测受单机资源限制未做全量阶梯基准报告，以下为实测并发态结果）：

| 测试编号 | 并发场景 | 并发规模 | 实测结果摘要 |
| --- | --- | --- | --- |
| **P0-3A** | 同场地同时间片瞬间争抢 | 100 线程集合点 | HTTP `200=1, 409=99`，MySQL 仅生成 1 条占用、1 笔预约、1 笔订单（零超卖） |
| **P0-3B** | 交叉连片争抢（18-20 点 vs 19-21 点） | 100 线程集合点 | HTTP `200=1, 409=99`，`occupancy=2` 且同属 1 笔预约（全成全败，零部分占片） |
| **P0-3C** | 同用户并发抢 20 个不同空闲片（限单防击穿） | 20 线程集合点 | 初期暴露限单绕过，新增 `uk_booking_active_unpaid_user` 与用户锁修复后复测：`200=1, 409=19`，MySQL `booking=1` |
| **C-1** | 同 `Idempotency-Key` 并发重放预约 | 20 线程集合点 | HTTP `200=1, 409=19`，MySQL 仅创建 1 笔预约与 1 笔订单（无 5xx 冲突） |
| **C-2** | 同待支付订单并发支付 | 20 线程集合点 | HTTP `200=1, 409=19`，`payment_record` 仅 1 条 `SUCCEEDED`，预约最终收敛为 `CONFIRMED` |
| **C-3** | 同订单支付与未支付取消并发竞态 | 10 vs 10 集合点 | 状态严格收敛一致（未出现已支付丢场地或已关单仍占片） |
| **C-4** | 已支付确认预约并发取消与退款 | 20 线程集合点 | HTTP `202=1, 409=19`，`refund_record` 仅 1 条 `SUCCEEDED`，异步收敛后置 `CANCELLED` 并释放占片 |
| **C-5** | Refresh Token 并发单次轮换 | 20 线程集合点 | HTTP `200=1, 401=19`，Redis Lua 原子轮换仅成功 1 次 |

---

## 十、项目目录结构

```text
sports-venue-platform/
├── pom.xml                             # Maven 父工程与统一依赖版本管理
├── AGENTS.md                           # 协作规范与项目状态基线
├── README.md                           # 项目总览与使用指南
├── common/                             # 通用响应、异常、MyBatis-Plus 与网关/内部认证自动装配
├── gateway-service/                    # Spring Cloud Gateway 统一网关 (:8080)
├── user-service/                       # 用户认证、角色与商家成员关系服务 (:8081)
├── venue-service/                      # 商家入驻、场馆发现、场地排期定价与治理申诉服务 (:8082)
├── booking-service/                    # 可约时间片、并发占片锁、预约与退款发起服务 (:8083)
├── order-service/                      # 订单快照、模拟支付、超时关单、退款与 Outbox 服务 (:8084)
├── frontend/                           # Vue 3 + TypeScript + Element Plus 三端前端 (:5173)
├── database/                           # 分库建表 DDL、README 与历史增量迁移脚本
├── docs/                               # 需求文档、架构/数据模型设计、HTML 交互流程图与历史归档
└── perf/                               # 独立 JMeter 测试计划、压测造数/清理/回归脚本与压测说明
```

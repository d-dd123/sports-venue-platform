# 项目接手说明

开始新任务前，先阅读本文件、用户最新请求并检查工作区。以需求和设计文档为业务事实来源；本文件记录长期约束及经核实的项目状态。完成重要里程碑后更新“当前状态”。

## 项目概况

运动场馆预约与运营管理系统 v1.0，技术栈为 Java 21、Spring Boot 3、Maven、MySQL 8、Redis/Lua、RocketMQ 和 Vue 3。

Maven 模块包括：

- `common`：普通 JAR，存放跨服务共享的通用代码（`ApiResult`、`common.auth` 下的 `context / constant / verifier / support / config` 自动装配体系，统一提供网关可信头认证、`X-Service-Key` 内部认证与 `@CurrentUser` 解析）。
- `gateway-service`：Spring Cloud Gateway（WebFlux）统一入口，负责路由转发、封堵 `/internal/**`、JWT 验签、Redis `auth:session:{sid}` 校验以及 `X-Gateway-Key` / `X-User-*` 上下文透传。
- `user-service`、`venue-service`、`booking-service`、`order-service`：业务服务。

## 文档入口

- 项目介绍：`运动场馆预约与运营管理系统_项目介绍(初版参考).md`
- v1.0 需求：`docs/requirements/01-项目需求.md`
- 架构与交易协作：`docs/design/01-核心架构与交易协作.md`
- 数据模型：`docs/design/02-核心数据模型与表设计.md`
- 接口动态流程图：`docs/design/diagrams/`（注册、登录、鉴权、退出、刷新及核心预约订单全链路离线交互式 HTML）
- 文档导航：`docs/README.md`
- 数据库说明及 DDL：`database/README.md`、`database/*.sql`、`database/migrations/`
- user-service API 契约：`user-service/src/main/resources/static/openapi/user-service-v1.yaml`，供 Apifox 导入。
- venue-service 商家/场馆/发现契约：`venue-service/src/main/resources/static/openapi/venue-service-v1.yaml`，供 Apifox 导入。
- booking-service 预约与可约时间片契约：`booking-service/src/main/resources/static/openapi/booking-service-v1.yaml`，供 Apifox 导入。
- order-service 订单与支付契约：`order-service/src/main/resources/static/openapi/order-service-v1.yaml`，供 Apifox 导入。

## 开发约定

- 保持 `user-service`、`venue-service`、`booking-service`、`order-service` 的业务边界。Gateway 属于基础设施；`notification-service` 不在 v1.0 范围内。
- 每个服务拥有自己的数据，不得直接访问其他服务的数据表。表间关系通过逻辑 ID 及服务 API/消息校验；数据库不建物理外键。
- `user_account` 是登录身份；商家主体归 venue-service 管理，商家成员授权关系归 user-service 管理，不另建商家登录账号。
- `booking-service` 拥有预约状态和时间片占用；`order-service` 拥有订单状态和支付结果。跨服务协作须考虑幂等、事务边界和补偿。
- 预约仅支持同一场地、同一营业日内连续的 60 分钟时间片；多片必须全成或全败。订单支付期限和临时占用期限为创建后 15 分钟，迟到支付不得重新激活已关闭订单。
- 用 `occupancy_slot` 主键 `(court_id, slot_start_at_utc)` 防止重叠预约（固定 60 分钟整片，无记录代表空闲），不可只依赖 Redis TTL 释放数据库占用。订单保留创建时商家归属和逐片价格快照。
- 主键和保证业务正确性的唯一约束不可随意移除；普通查询索引根据真实查询和压测评估。
- 多个服务确实会共用的通用类型、工具或常量，优先放入 `common`，并保持其轻量、无业务领域依赖。服务专属的 Entity、Mapper、DTO、异常、认证和业务规则留在所属服务。新增多模块共用的依赖版本放根 POM 的 `dependencyManagement`；各模块只声明自己实际使用的依赖。
- API 契约以 OpenAPI YAML 为准；公开接口使用 `/api/...`，服务间接口使用 `/internal/...`。成功/失败响应体使用 `ApiResult`，不包含 `traceId`；HTTP 状态码单独表达 HTTP 结果。
- v1.0 认证基线：HS256 JWT，访问令牌 30 分钟；Redis refresh session 7 天、单次轮换、仅保存摘要；BCrypt cost 10，密码至少 8 个字符且不超过 72 个 UTF-8 字节；手机号为中国大陆 11 位数字。内部接口使用独立 `X-Service-Key`。密钥只从本机未提交配置读取，不得提交或输出凭据。
- 未经用户明确要求，不扩展 v1.0 范围，不提交本机数据库配置。DDL 成功不等同于业务实现或测试通过。

## 包与类管理规则

以 user-service 为参考，其他服务照此组织：

```
com.sportsvenue.<service>
├── <Service>Application
├── config/       服务级配置（如全局 Clock）
├── shared/       服务内跨业务共享：web（全局异常处理）、exception（BusinessException）、validation
├── security/     令牌与凭据基础能力（jwt、session、password、dto），不依赖任何业务包
└── <业务能力>/   如 user-service 的 auth、account、role；后续如 membership
```

- 一级包按业务能力划分；二级包只能从固定词表选：`controller / service / dto / entity / mapper / exception / constant / support / config`。层级不超过三级（例如不出现 `auth.session.service`），只在有类时建包。
- 表的拥有者唯一：Entity 与 Mapper 放在拥有该表的业务包（`user_account` 归 `account`，`role` 和 `user_role` 归 `role`）。其他包可以只读调用其 Mapper，写操作经拥有者的 Service。Mapper 加 `@Mapper`，由启动类的 `@MapperScan(annotationClass = Mapper.class)` 扫描。
- 依赖单向：`controller → service → mapper`；业务包之间单向依赖，`security` 和 `shared` 不得依赖业务包。出现双向依赖时，把共用部分下沉到 `security` 或 `shared`。
- 共享范围决定位置：只有一个业务用 → 放所属业务包；服务内多个业务用 → `shared`；多个服务都用 → `common` 模块。服务内不使用 `common` 作包名。
- 一个 OpenAPI schema 对应一个 Java 类，类名与 schema 名一致，不同接口复用同一个类（如注册和登录都返回 `AuthResult`）。
- 后缀统一：`XxxRequest`、`XxxController`、`XxxService`、`XxxEntity`、`XxxMapper`、`XxxProperties`、`XxxConfiguration`、`XxxException`。响应 DTO 和内部值对象用 `record`；含密码的请求 DTO 用 class，且不生成 `toString`。
- Entity 转 DTO 用 DTO 上的静态工厂（如 `UserProfile.from(account, roles)`）。状态码和角色码使用 `constant` 包的常量，不在业务代码中硬编码字符串。
- 可预期业务异常继承 `com.sportsvenue.common.exception.BusinessException(HttpStatus, code, message)`，由 `common` 自动装配的全局异常处理器（`CommonWebAutoConfiguration` + `ApiExceptionHandler`）统一转换，新增异常不需要修改处理器。`message` 会返回给客户端，不得包含敏感信息。
- 测试类的包路径与被测类一致。

## 当前状态

- 预约助手作为独立 Python 服务接入。Vue 消费端 `/assistant` 经受保护的网关接口 `POST /api/assistant/ask` 访问 FastAPI（默认 8085），使用独立 SQLite FTS5 规则索引和可选的 LangChain/Ollama 生成。启动与维护说明见 `assistant-service/README.md`。

- 四个业务服务、`common` 与 `gateway-service` 模块已建立，使用 Java 21、Spring Boot 3.5.3 与 Spring Cloud 2025.0.0。`common` 提供 `ApiResult<T>`、`PageResult<T>`、`BusinessException`、自动装配的 Servlet 全局异常处理（`com.sportsvenue.common.web`：`ApiExceptionHandler`、`CommonWebAutoConfiguration`）、自动装配的 MyBatis-Plus MySQL 分页插件（`com.sportsvenue.common.mybatis`：`CommonMybatisPlusAutoConfiguration`，按条件装配且依赖声明为 `optional` 不污染网关），以及按职责分层的 `com.sportsvenue.common.auth`（`context`：`AuthenticatedUser`、`@CurrentUser`；`constant`：`GatewayAuthHeaders`；`verifier`：`GatewayAuthProperties`、`GatewayKeyVerifier`、`InternalServiceProperties`、`ServiceKeyVerifier`；`support`：`GatewayHeaderAuthenticationFilter`、`ServiceKeyAuthenticationFilter`、`CurrentUserArgumentResolver`、`SecurityErrorResponseWriter`；`config`：`ApiAuthorizationCustomizer`、`AuthWebAutoConfiguration`、`ServiceSecurityAutoConfiguration`，并通过 `AutoConfiguration.imports` 自动装配）。
- `gateway-service` 已实现统一路由（8080 -> `user-service` 8081、`booking-service` 8083 优先匹配 `/api/venues/*/availability` 与 `/api/bookings/**`、`venue-service` 8082、`order-service` 8084 匹配 `/api/orders/**`、`/api/merchant/orders/**` 与 `/api/admin/orders/**`）、`/internal/**` 封堵（`InternalPathBlockFilter`）、JWT HS256 验签、Redis `auth:session:{sid}` 检查、调用 `user-service` `GET /internal/users/{userId}/authorization` 核对权威账号状态/`token_version`/最新角色（`UserAuthorizationClient`）、防伪造头清洗以及 `X-Gateway-Key` / `X-User-*` 请求头注入。
- `venue-service` 已接入 `common.auth` 自动装配、`MyBatis-Plus`、`RestClient` 内部调用（`UserMembershipClient`）及 `venue_audit_log` 审计服务，并已实现商家入驻与审核 5 个接口（`POST /api/merchants/applications`、`GET /api/merchants/applications/me`、`GET /api/admin/merchant-applications`、`POST /api/admin/merchant-applications/{merchantId}/review`、`PATCH /api/admin/merchants/{merchantId}/status`）、场馆基础管理与平台审核监管 8 个接口（`POST /api/venues`、`GET /api/venues/mine`、`PUT /api/venues/{venueId}`、`PATCH /api/venues/{venueId}/status`、`GET /api/admin/venues`、`POST /api/admin/venues/{venueId}/review`、`PATCH /api/admin/venues/{venueId}/offline`、`PATCH /api/admin/venues/{venueId}/restore`）、场地管理 4 个接口（`GET /api/venues/{venueId}/courts`、`POST /api/venues/{venueId}/courts`、`PUT /api/venues/{venueId}/courts/{courtId}`、`PATCH /api/venues/{venueId}/courts/{courtId}/status`）、营业排期与特殊日期 5 个接口（`GET /api/venues/{venueId}/schedules`、`PUT /api/venues/{venueId}/schedules`、`GET /api/venues/{venueId}/special-dates`、`PUT /api/venues/{venueId}/special-dates/{businessDate}`、`DELETE /api/venues/{venueId}/special-dates/{businessDate}`）、价格规则 4 个接口（`GET /api/venues/{venueId}/price-rules`、`POST /api/venues/{venueId}/price-rules`、`PUT /api/venues/{venueId}/price-rules/{priceRuleId}`、`DELETE /api/venues/{venueId}/price-rules/{priceRuleId}`）以及场馆发现 2 个接口（`GET /api/venues` 支持 `sportType`/`city`/`district`/`keyword`，`GET /api/venues/{venueId}` 返回可见详情，均要求登录态）以及内部预约规则快照接口 `GET /internal/venues/{venueId}/booking-rules`（`X-Service-Key` 认证）；`venue-service` 对外契约接口已全部完成，前端 `/venues` 与 `/venues/:venueId` 页面已上线。
- `booking-service` 已接入 `common`（网关/内部认证、全局异常、MyBatis-Plus 分页与 `ApiResult.of`）、`Redis/Lua` 多片前置锁（`acquire_booking_slot_locks.lua` / `release_booking_slot_locks.lua`）、`RestClient`（`VenueRulesClient` 与 `OrderServiceClient`）、共享报价工具 `VenueSlotPricingSupport`、`occupancy_slot` 批量/事务占用控制及 `org.apache.rocketmq:rocketmq-client:5.3.2`，已完成核心交易闭环第 1 批（`GET /api/venues/{venueId}/availability` 支持未来 29 天查看）、第 2 阶段（`POST /api/bookings` 限未来一周预约/4 片连选与 1 笔未支付上限/`expectedTotalAmount` 变价保护/`200`/`202` 返回、`GET /api/bookings/me`、`GET /api/bookings/{bookingId}`、`BookingCompensationService` 四类状态补偿 `RECONCILE_ORDER_PENDING`/`RECONCILE_PENDING_PAYMENT`/`RECONCILE_CONFIRMING`/`RECONCILE_RELEASING`、四类定时对账扫描及 `version` 乐观锁防旧任务覆盖）以及阶段 3 第 3 小批 RocketMQ 5.x 消费者（`OrderEventRocketMqConsumer`、`BookingOrderEventService`、`inbox` 包 `MessageInboxService` 幂等去重消费 `OrderPaid`/`OrderClosed` 生效或释放 `occupancy_slot`）；`booking_compensation_task.task_type` 已扩宽为 `VARCHAR(32)`。
- `order-service` 已接入 `common`（网关/内部认证、全局异常、MyBatis-Plus 分页）、`ClockConfiguration`、`RestClient` 内部调用（`UserMembershipClient`）、`org.apache.rocketmq:rocketmq-client:5.3.2` 及订单/支付/发件箱核心数据访问层，已完成全部契约接口：`POST /internal/orders`（`X-Service-Key`、请求体 SHA-256 幂等校验、逐片金额校验、15 分钟支付截止与 `order_price_snapshot` 写入）、`GET /internal/orders/by-booking/{bookingId}`、`GET /api/orders/me`（本人订单分页）、`GET /api/orders/{orderId}`（本人订单详情含价格快照与支付尝试记录）、`POST /api/orders/{orderId}/pay`（行锁裁决、幂等键摘要防重放、`successful_order_guard` 唯一保护、超时空窗期惰性关单与同事务 `OrderPaid`/`OrderClosed` 写入 `message_outbox`）、`POST /api/orders/{orderId}/cancel`（行锁与 `CANCEL` 幂等校验、超时惰性关单、`USER_CANCEL` 关闭与 `OrderClosed` 落库）、`OrderTimeoutCloseService` 定时超时关单扫描（`order.timeout` 配置驱动）、`OrderOutboxRelayService` + `OrderEventRocketMqProducer` 定时租约占领与 RocketMQ 5.x Outbox 投递，以及商家只读查询 `GET /api/merchant/orders`、`GET /api/merchant/orders/{orderId}`（调 `user-service` 取得 `ACTIVE` `merchantId`，仅按 `merchant_id_snapshot` 过滤）与平台只读查询 `GET /api/admin/orders`、`GET /api/admin/orders/{orderId}`；前端订单详情页交易闭环（`OrderDetailView.vue`）及三端订单列表页（`/orders`、`MyOrdersView.vue`；`/merchant/orders`、`MerchantOrderView.vue`；`/admin/orders`、`AdminOrderView.vue`）均已上线。
- user-service 已实现 `POST /api/users` 注册、`POST /api/auth/sessions` 登录、`POST /api/auth/tokens/refresh` 刷新令牌单次轮换（基于 Redis Lua 原子轮换）、`DELETE /api/auth/sessions/current` 退出当前会话（基于 Redis Lua 原子删除会话）、`GET /api/users/me` 查看当前用户资料、`PATCH /api/users/me/nickname` 修改当前用户昵称、`PATCH /api/users/me/phone` 验证当前密码后更换登录手机号和 `PATCH /api/users/me/password` 验证当前密码后修改登录密码；已实现平台用户管理 4 个接口（`GET /api/admin/users`、`PATCH /api/admin/users/{userId}/status`、`PATCH /api/admin/users/{userId}/profile`、`PUT /api/admin/users/{userId}/roles/platform-admin`，含 `admin_audit_log` 审计与最后管理员保护）以及 3 个内部接口（`GET /internal/users/{userId}/authorization`、`GET /internal/users/{userId}/merchant-membership`、`POST /internal/merchant-memberships`）与受控首个 `PLATFORM_ADMIN` 启动初始化器（`PlatformAdminInitializer`）；保留 JWT 签发，已将 JWT 验签解析抽取至 `gateway-service`，WebMvc `@CurrentUser` 解析及双 `SecurityFilterChain`（`/internal/**` 与 `/api/**`）已统一沉降为 `common.auth.config` 自动装配，`user-service` 的 `SecurityConfiguration` 仅通过 `ApiAuthorizationCustomizer` 声明自身公开路由白名单；Redis 仅维护 `auth:session:{sid}` 与 `auth:refresh:{refreshHash}`；注册与登录共用 `AuthResult` / `UserProfile` 响应模型，前端 `/admin/users` 用户管理页已上线。包结构已按“包与类管理规则”重构。
- 需求与契约已按精简模型更新：全局角色包含 `USER`、`MERCHANT`、`PLATFORM_ADMIN`；一账号最多归属 1 个商家，一商家可含多个平等权限成员账号；驳回后支持原商家记录修改重申；场馆合并为 `review_status` + `venue_status`，移除 `venue_merchant_history` 及规则版本字段；`user-service-v1.yaml` 与 `venue-service-v1.yaml` 已同步更新。
- 本机 MySQL 8.0.46 已建立四个 schema；`role` 表已增量写入 `MERCHANT`（`USER`、`PLATFORM_ADMIN`、`MERCHANT` 共 3 个角色），`user_account` 与 `user_role` 数据完整保留，`merchant_membership`（8 列）、`sports_venue_venue_db` 8 张精简表（含 `venue_sport_type`）、`sports_venue_booking_db` 7 张精简表（`booking` 移除 `created_by_user_id`/`currency` 及规则版本列并新增 `venue_name_snapshot`/`court_code_snapshot`/`sport_type_snapshot`，`booking_slot` 仅保留 `booking_slot_id`/`booking_id`/`court_id`/`slot_start_at_utc`/`unit_amount`/`created_at`，`occupancy_minute` 调整为 60 分钟整片占用的 `occupancy_slot` 且去掉 `FREE` 状态）以及 `sports_venue_order_db` 6 张精简表（`orders` 移除 `currency`/`created_by_user_id` 并补齐展示快照、`venue_zone_id` 与 `slot_count`，`order_price_snapshot` 精简为 7 列并与 `booking_slot` 对齐，`payment_record` 移除 `currency`）均已同步生效。
- 本机 user schema 的昵称、`token_version` 和手机号字段更新已执行。对应增量脚本在 `database/migrations/`，均为有前置检查要求的历史脚本；不要重复执行，也不要重建 schema/表或清空数据。`CREATE TABLE IF NOT EXISTS` 不会迁移已有表结构。
- 最近验证：`mvn -o clean verify` 全模块离线构建通过（7 个 Maven 模块均 `SUCCESS`，`rocketmq-client:5.3.2` 已缓存至本地 Maven 仓库，当前仓库不含单元测试文件）；前端 `npm.cmd run type-check` 与 `npm.cmd run build` 均通过；本地 MySQL `sports_venue_booking_db` 已执行 `database/migrations/20261201_booking_compensation_task_types.sql`。v1.0 核心需求与契约接口均已实现，待本地全链路启动联调验证。

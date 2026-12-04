# 文档导航

业务范围见 v1.0 需求；服务职责、数据归属与协作边界见架构文档；表结构以数据模型和 SQL 为准；HTTP 契约以各服务 OpenAPI YAML 为准。

## 需求

- [运动场馆预约与运营管理系统需求（v1.0）](requirements/01-项目需求.md)：项目目标、角色权限、模块范围及首版业务和质量基线。

## 设计

- [核心架构与交易协作](design/01-核心架构与交易协作.md)：服务职责、权威数据归属、跨域授权和主要协作边界。
- [核心数据模型与表设计](design/02-核心数据模型与表设计.md)：核心实体、各服务表、约束及数据一致性设计。
- [user-service 用户注册动态流程图](design/diagrams/user-service-register-flow.html)：注册校验、MySQL 事务、Redis 会话创建与异常回滚补偿交互图。
- [user-service 用户登录动态流程图](design/diagrams/user-service-login-flow.html)：登录密码/状态校验顺序、全局角色加载与多端独立会话创建交互图。
- [user-service 鉴权与当前用户资料动态流程图](design/diagrams/user-service-auth-flow.html)：基于 Spring Security Filter Chain 的 JWT 权威鉴权与 `GET /api/users/me` 交互图。
- [user-service 退出当前会话动态流程图](design/diagrams/user-service-logout-flow.html)：`DELETE /api/auth/sessions/current` 的 Redis Lua 原子删除会话、多端隔离与 Fail-Closed 交互图。
- [user-service 刷新令牌单次轮换动态流程图](design/diagrams/user-service-refresh-flow.html)：`POST /api/auth/tokens/refresh` 的会话/版本校验与 Redis Lua CAS 原子轮换交互图。
- [核心预约与订单交易全链路动态流程图](design/diagrams/booking-order-lifecycle-flow.html)：预约创建、Redis/Lua + MySQL 防超卖占片、内部建单（200/202）、模拟支付/取消/超时、RocketMQ 5.x 生效释放及补偿对账交互图。

## API 契约与数据库

- [user-service OpenAPI YAML](../user-service/src/main/resources/static/openapi/user-service-v1.yaml)：账号认证、注册和成员授权等 HTTP 契约，供 Apifox 导入。
- [venue-service OpenAPI YAML](../venue-service/src/main/resources/static/openapi/venue-service-v1.yaml)：商家主体申请、场馆/场地/排期/定价、平台审核与场馆发现契约，供 Apifox 导入。
- [booking-service OpenAPI YAML](../booking-service/src/main/resources/static/openapi/booking-service-v1.yaml)：可预约时间片查询、预约提交与个人预约查询契约，供 Apifox 导入。
- [order-service OpenAPI YAML](../order-service/src/main/resources/static/openapi/order-service-v1.yaml)：内部建单反查、用户支付取消与三端订单查询契约，供 Apifox 导入。
- [数据库说明](../database/README.md)、`database/*.sql` 和 `database/migrations/`：本地建库说明、服务 SQL 和增量脚本。

商家主体及申请状态归 venue-service；登录账号、USER/PLATFORM_ADMIN 全局角色和 OWNER 成员授权归 user-service。商家主体和授权关系不构成独立登录账号。

## 预约助手

- [接入、部署、知识库维护及验证](../assistant-service/README.md)
- [预约助手 OpenAPI YAML](../assistant-service/openapi.yaml)

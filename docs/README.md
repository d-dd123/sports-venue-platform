# 文档导航

项目总览请先阅读根目录 [README.md](../README.md)；业务范围见 v1.0 需求；服务职责、数据归属与协作边界见架构文档；表结构以数据模型和 SQL 为准；HTTP 契约以各服务 OpenAPI YAML 为准。

## 需求

- [运动场馆预约与运营管理系统需求（v1.0）](requirements/01-项目需求与功能.md)：项目目标、角色权限、模块范围及首版业务和质量基线。
- [项目介绍（历史初版参考）](archive/项目介绍-初版参考.md)：项目立项初版业务介绍归档稿（具体实现与状态机以 v1.0 需求及源码为准）。

## 设计

- [核心架构与交易协作](design/01-核心架构与交易协作.md)：服务职责、权威数据归属、跨域授权和主要协作边界。
- [核心数据模型与表设计](design/02-核心数据模型与表设计.md)：核心实体、各服务表、约束及数据一致性设计。
- [user-service 用户注册动态流程图](design/diagrams/user-service-register-flow.html)：注册校验、MySQL 事务、Redis 会话创建与异常回滚补偿交互图。
- [user-service 用户登录动态流程图](design/diagrams/user-service-login-flow.html)：登录密码/状态校验顺序、全局角色加载与多端独立会话创建交互图。
- [user-service 鉴权与当前用户资料动态流程图](design/diagrams/user-service-auth-flow.html)：基于 Spring Security Filter Chain 的 JWT 权威鉴权与 `GET /api/users/me` 交互图。
- [user-service 退出当前会话动态流程图](design/diagrams/user-service-logout-flow.html)：`DELETE /api/auth/sessions/current` 的 Redis Lua 原子删除会话、多端隔离与 Fail-Closed 交互图。
- [user-service 刷新令牌单次轮换动态流程图](design/diagrams/user-service-refresh-flow.html)：`POST /api/auth/tokens/refresh` 的会话/版本校验与 Redis Lua CAS 原子轮换交互图。
- [核心预约与订单交易全链路动态流程图](design/diagrams/booking-order-lifecycle-flow.html)：预约创建、Redis/Lua + MySQL 防超卖占片、内部建单（200/202）、模拟支付/取消/超时、RocketMQ 5.x 生效释放及补偿对账交互图。

## API 契约、数据库与压测

- [user-service OpenAPI YAML](../user-service/src/main/resources/static/openapi/user-service-v1.yaml)：账号认证、注册、成员授权与内部批量昵称查询等 HTTP 契约，供 Apifox 导入。
- [venue-service OpenAPI YAML](../venue-service/src/main/resources/static/openapi/venue-service-v1.yaml)：商家入驻、场馆/场地/排期/定价、平台审核、治理申诉与场馆发现契约，供 Apifox 导入。
- [booking-service OpenAPI YAML](../booking-service/src/main/resources/static/openapi/booking-service-v1.yaml)：可预约时间片查询、预约提交、个人预约查询与支付后取消退款契约，供 Apifox 导入。
- [order-service OpenAPI YAML](../order-service/src/main/resources/static/openapi/order-service-v1.yaml)：内部建单与退款、用户支付取消与三端只读订单查询契约，供 Apifox 导入。
- [数据库说明](../database/README.md)：本地建库说明、`database/*.sql` 基准 DDL 与 `database/migrations/` 增量迁移脚本说明。
- [性能与并发压测套件说明](../perf/README.md)：JMeter 测试计划、压测初始化脚本与并发正确性回归验证说明。

## 后端问题追踪与优化留痕

- [后端问题追踪与优化总览](optimization/README.md)：目录说明与已落地改造速查。
- [后端已知问题清单](optimization/known-issues.md)：`I-01` ~ `I-17` 经源码核实的问题台账与处理状态。
- [后端问题对应解决方案](optimization/roadmap.md)：与 `I-01` ~ `I-17` 一一对应的已落地解决方案。
- 改造前后效果记录见 `docs/optimization/records/`（已收录 [I-01](optimization/records/i-01-db-indexes.md)、[I-02](optimization/records/i-02-booking-order-consistency.md)、[I-03](optimization/records/i-03-bigdecimal-dos.md)、[I-04](optimization/records/i-04-exception-handler.md)、[I-05](optimization/records/i-05-gateway-error-and-cors.md)、[I-06](optimization/records/i-06-booking-compensation-idempotency.md)、[I-07](optimization/records/i-07-admin-mvcc-and-appeal-deadlock.md)、[I-08](optimization/records/i-08-order-no-and-authz-client.md)、[I-09](optimization/records/i-09-mq-inbox-outbox.md)、[I-10](optimization/records/i-10-scheduling-and-dead-starvation.md)、[I-11](optimization/records/i-11-transaction-boundaries.md)、[I-12](optimization/records/i-12-gateway-auth-cache.md)、[I-13](optimization/records/i-13-venue-availability-cache.md)、[I-14](optimization/records/i-14-booking-hotspot.md)、[I-15](optimization/records/i-15-resilience-and-rate-limit.md)、[I-16](optimization/records/i-16-redis-timeout-and-cluster.md)、[I-17](optimization/records/i-17-cleanup-tracing-and-metrics.md)）。

> 商家主体及申请/治理申诉归 `venue-service`；登录账号、`USER`/`MERCHANT`/`PLATFORM_ADMIN` 全局角色和商家成员授权关系归 `user-service`。商家主体和授权关系不构成独立登录账号。

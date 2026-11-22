# 项目接手说明

## 新对话从这里开始

开始新任务时，先阅读本文件和用户最新请求，并检查当前工作区，确认下面的进度记录仍然准确。需求和设计文档是详细内容的事实来源。本文件只保留长期有效的项目背景、关键约束和当前进度；重要里程碑完成后应更新进度。

## 项目简介

本项目是用于 Java 后端简历展示的运动场馆预约与运营管理系统。当前 v1.0 聚焦场馆发现、商家运营、预约、模拟支付、订单超时处理和平台基础管理。

规划技术栈：Java 21、Spring Boot 3、Spring Cloud、MySQL 8、Redis/Lua、RocketMQ、Maven 和 Vue 3。仓库包含 `common` 普通 Maven JAR 模块及 user、venue、booking、order 四个 Spring Boot 服务；user-service 已实现注册接口，其余业务接口待开发。

## 文档索引

- 项目介绍：`运动场馆预约与运营管理系统_项目介绍(初版参考).md`
- v1.0 需求基线：`docs/requirements/01-项目需求总览.md` 至 `04-需求风险与待确认问题.md`
- 核心架构与交易协作：`docs/design/01-核心架构与交易协作.md`
- 核心数据模型与表设计：`docs/design/02-核心数据模型与表设计.md`
- user-service 接口与认证设计：`docs/design/03-user-service接口与认证设计.md`
- user-service 用户注册接口流程图：`docs/design/04-user-service用户注册接口流程图.md`
- 数据库建表说明：`database/README.md` 及四个服务 SQL 文件

如文档之间出现差异，以已确认的 v1.0 需求和最新设计文档为准。未经用户明确要求，不扩展 v1.0 范围。

## 已确定的架构与业务规则

- 保留 `user-service`、`venue-service`、`booking-service`、`order-service` 四个业务边界。Gateway 属于基础设施；`notification-service` 不纳入 v1.0。
- 各服务拥有自己的数据，不得直接读写其他服务的数据表。数据库不建物理外键，表间关系通过逻辑 ID 和服务/API 校验维护。
- `user_account` 表示登录身份；商家经营主体由 venue-service 管理，账号与商家的授权关系由 user-service 的成员关系管理。不要为商家再建一套登录账号。
- booking-service 拥有预约状态和时间片占用；order-service 拥有订单状态和支付结果。两者通过 API/消息协作，并保持幂等和补偿处理。
- v1.0 预约只允许同一场地、同一营业日内连续的 60 分钟时间片，多个时间片必须全部成功或全部失败。支付期限和临时占用期限为订单创建后 15 分钟；迟到支付不能重新激活已关闭订单。
- 用 `occupancy_minute` 主键 `(court_id, minute_start_at_utc)` 防止重叠预约。不能只依赖 Redis TTL 释放数据库占用。
- 订单保存创建时的商家归属和逐片价格快照。场馆转让或价格变化不能改写历史订单。
- 保留主键和保证正确性的唯一约束，包括一个预约最多一张订单、一个订单最多一条成功支付记录。普通查询索引可在有实际查询和压测结果后增加。

## 当前进度

- v1.0 需求、核心架构和数据设计已记录在 `docs/`。
- 本机 MySQL 8.0.46 已创建四个 schema：`sports_venue_user_db`（5 张表）、`sports_venue_venue_db`（8 张）、`sports_venue_booking_db`（8 张）、`sports_venue_order_db`（6 张），合计 27 张表。
- 已初始化 `USER` 和 `PLATFORM_ADMIN` 两个角色；没有创建示例用户或商家。
- 首次执行时 user-service 表注释曾因客户端字符集错误乱码，现已修复表和字段注释。执行中文 SQL 文件时使用 `--default-character-set=utf8mb4`。
- SQL 使用 `CREATE TABLE IF NOT EXISTS`；重复运行不会迁移或更新已有表结构。未经用户明确要求且未检查数据影响，不要删除或重建数据库。
- 四个 Spring Boot 服务骨架（user、venue、booking、order）已创建，使用 Java 21、Spring Boot 3.5.3 和 Maven 多模块构建。
- 根 Maven 工程已加入普通 JAR 模块 `common`；user-service 依赖该模块。通用响应类 `ApiResult<T>` 已迁移至 `common/src/main/java/com/sportsvenue/common/response/ApiResult.java`，保留 `code`、`message`、`data`、可选 `details`，不含 `traceId`。该模块仅依赖 Jackson annotations 和 provided 范围的 Lombok；其他服务暂未添加依赖。
- 用户已报告 `mvn -pl user-service -am test` 构建及现有测试成功；未启动服务或连接数据库验证本次模块迁移。
- `mvn clean verify` 已通过；用户已启动四个服务并确认健康检查正常。user-service 已有注册接口实现，其他业务接口仍待开发。
- user-service OpenAPI 3.1 唯一契约位于 `user-service/src/main/resources/static/openapi/user-service-v1.yaml`，供 Apifox 导入和调试；公开接口使用 `/api/...`，内部接口使用 `/internal/...`。v1.0 认证参数已确认：HS256、访问令牌 30 分钟、Redis refresh session 7 天单次轮换且只存摘要、BCrypt cost 10（至少 8 字符且最多 72 UTF-8 字节）、中国大陆 11 位手机号、手机号变更后撤销全部会话、内部接口使用独立 `X-Service-Key`。刷新校验账号状态与 `token_version`；浏览器 refresh token 存储策略留到前端接入阶段。
- 已通过 `sports-venue` 登录路径只读检查并执行 `database/migrations/20261118_user_account_nickname_token_version.sql`：本机 `sports_venue_user_db.user_account` 已有 NOT NULL `nickname` 和默认 0 的 `token_version`；执行前账号数为 0，执行后账号数仍为 0，两个 ACTIVE 角色及原角色关系数据保留。该脚本仅适用于执行前确认两字段缺失的既有 schema；全量 `user-service.sql` 的 `CREATE TABLE IF NOT EXISTS` 不会更新旧表结构。
- `database/user-service.sql` 将手机号限定为 `VARCHAR(11)` 并添加 11 位数字 CHECK。已通过 `sports-venue` 登录路径执行 `database/migrations/20261118_user_phone_china_mobile.sql`：执行前 `phone` 为 `VARCHAR(32)`，账号数为 0、格式异常数为 0 且 CHECK 缺失；执行后字段为 `VARCHAR(11)`、CHECK 已启用，账号数仍为 0。该非幂等脚本已执行，不得再次运行。
- user-service 已实现 `POST /api/users` 注册入口：包括 DTO 校验、MyBatis-Plus 账号和 USER 角色事务写入、JWT 签发及 Redis refresh session 创建。用户已报告注册代码与测试完成；接口契约仍由 OpenAPI YAML 维护。其他 user-service 业务接口和集成测试仍待后续实现/完善。

## 建议的下一步

依已确认的 user-service OpenAPI 契约继续实现用户账号/角色能力及测试；之后推进场馆运营能力，最后实现预约与订单交易闭环。浏览器 refresh token 存储策略在前端接入阶段确定。

## 工作约束

- 所有实现与 v1.0 范围及现有服务/数据归属保持一致。
- 不编造密码、不在对话或提交内容中泄露凭据，也不提交本机数据库登录配置。
- DDL 执行成功不代表业务功能已实现或测试通过。
- 每次完成重要里程碑后，更新“当前进度”和“建议的下一步”，只记录已核实的信息。保持本文件精简，详细规则链接到对应文档，不重复抄写。

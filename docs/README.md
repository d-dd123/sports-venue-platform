# 文档导航

业务范围见 v1.0 需求；服务职责、数据归属与协作边界见架构文档；表结构以数据模型和 SQL 为准；HTTP 契约以各服务 OpenAPI YAML 为准。

## 需求

- [运动场馆预约与运营管理系统需求（v1.0）](requirements/01-项目需求.md)：项目目标、角色权限、模块范围及首版业务和质量基线。

## 设计

- [核心架构与交易协作](design/01-核心架构与交易协作.md)：服务职责、权威数据归属、跨域授权和主要协作边界。
- [核心数据模型与表设计](design/02-核心数据模型与表设计.md)：核心实体、各服务表、约束及数据一致性设计。
- [user-service 用户注册流程图](design/04-user-service用户注册接口流程图.md)：注册处理流程、事务边界和 Redis 会话创建补偿说明。
- [user-service 用户登录流程图](design/05-user-service用户登录接口流程图.md)：登录校验顺序、防账号枚举、多端独立会话创建与异常映射说明。
- [user-service 鉴权与当前用户资料流程图](design/06-user-service鉴权与当前用户资料接口流程图.md)：基于 Spring Security Filter Chain 的 JWT 权威鉴权架构与 `GET /api/users/me` 流程说明（[离线交互式 HTML 图](design/diagrams/06-user-service-auth-flow.html)）。

## API 契约与数据库

- [user-service OpenAPI YAML](../user-service/src/main/resources/static/openapi/user-service-v1.yaml)：账号认证、注册和成员授权等 HTTP 契约，供 Apifox 导入。
- [venue-service OpenAPI YAML](../venue-service/src/main/resources/static/openapi/venue-service-v1.yaml)：商家主体申请、申请状态查询和平台审核契约，供 Apifox 导入。
- [数据库说明](../database/README.md)、`database/*.sql` 和 `database/migrations/`：本地建库说明、服务 SQL 和增量脚本。

商家主体及申请状态归 venue-service；登录账号、USER/PLATFORM_ADMIN 全局角色和 OWNER 成员授权归 user-service。商家主体和授权关系不构成独立登录账号。

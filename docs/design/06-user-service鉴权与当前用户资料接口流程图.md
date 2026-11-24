# user-service 访问令牌鉴权与当前用户资料接口流程图

本文描述基于 **Spring Security Filter Chain** 的无状态 JWT 认证与授权架构，以及 `GET /api/users/me` 查看当前用户资料的完整流程。契约以 [user-service-v1.yaml](../../user-service/src/main/resources/static/openapi/user-service-v1.yaml) 为准。

## 主流程与异常路径

```mermaid
flowchart TD
    client["客户端发送 HTTP 请求<br/>例如 GET /api/users/me<br/>Authorization: Bearer &lt;accessToken&gt;"]
    filterChain["Spring Security Filter Chain<br/>无状态 SessionCreationPolicy.STATELESS"]
    shouldFilter{"JwtAuthenticationFilter.shouldNotFilter？<br/>（跳过非 /api/** 与注册/登录/刷新公开端点）"}
    jwtFilter["JwtAuthenticationFilter<br/>读取 Authorization 请求头"]
    hasHeader{"携带了 Authorization 头？"}
    authService["AccessTokenAuthService.authenticate<br/>1. 提取 Bearer Token<br/>2. JwtTokenService.parse（HS256/iss/aud/exp）<br/>3. Redis 撤销检查（sid / jti）<br/>4. MySQL 核对 ACTIVE 与 token_version<br/>5. 查询数据库最新有效全局角色"]
    authOk{"权威认证通过？"}
    filterError["清理 SecurityContext<br/>SecurityErrorResponseWriter 输出统一 ApiResult<br/>401 AUTH_INVALID_TOKEN / AUTH_SESSION_STALE<br/>或 503 AUTH_STATE_UNAVAILABLE"]
    setContext["构造 UsernamePasswordAuthenticationToken<br/>principal = AuthenticatedUser，authorities = ROLE_*<br/>写入 SecurityContextHolder"]
    authorize["Spring Security AuthorizationFilter<br/>校验路由授权规则与 @PreAuthorize<br/>（/api/admin/** 需 ROLE_PLATFORM_ADMIN）"]
    authzResult{"授权通过？"}
    entryPoint["AuthenticationEntryPoint<br/>HTTP 401 AUTH_INVALID_TOKEN"]
    accessDenied["AccessDeniedHandler<br/>HTTP 403 FORBIDDEN"]
    resolver["CurrentUserArgumentResolver<br/>从 SecurityContextHolder 提取 AuthenticatedUser<br/>注入 @CurrentUser 参数"]
    controller["AccountController.getCurrentUser<br/>调用 AccountService.getCurrentUser"]
    response200["返回 HTTP 200<br/>ApiResult: SUCCESS<br/>data = UserProfile（userId 为字符串）"]

    client --> filterChain --> shouldFilter
    shouldFilter -- 跳过 --> authorize
    shouldFilter -- 执行 --> jwtFilter --> hasHeader
    hasHeader -- 否 --> authorize
    hasHeader -- 是 --> authService --> authOk
    authOk -- 否 --> filterError
    authOk -- 是 --> setContext --> authorize
    authorize --> authzResult
    authzResult -- 未认证 --> entryPoint
    authzResult -- 角色不足 --> accessDenied
    authzResult -- 通过 --> resolver --> controller --> response200
```

## 分层设计与依赖边界

严格遵循 `AGENTS.md` 的单向依赖规则，`account` 仅依赖 `shared.web`，完全不依赖 `auth` 或 Spring Security：

| 包位置 | 组件 | 职责与依赖边界 |
|---|---|---|
| `shared.web` | `AuthenticatedUser`、`CurrentUser`、`ApiExceptionHandler` | 跨业务共享的已认证主体上下文、参数注解与全局异常处理；不依赖 `security` 或任何业务包 |
| `security.jwt` | `JwtTokenService.parse`、`ParsedAccessToken`、`InvalidAccessTokenException` | HS256 验签、校验 `alg/iss/aud/exp` 与载荷提取；不依赖任何业务包 |
| `security.session` | `RefreshSessionService.isAccessTokenRevoked` | 检查 `auth:revoked:session:{sid}` 与 `auth:revoked:jti:{jti}`；Redis 不可用时按 fail-closed 抛 503 |
| `auth.service` | `AccessTokenAuthService` | 编排完整的权威认证链路（JWT → Redis 撤销 → MySQL 账号状态与 `token_version` → 最新全局角色） |
| `auth.support` | `JwtAuthenticationFilter`、`SecurityErrorResponseWriter`、`CurrentUserArgumentResolver` | 提取 Bearer Token 并写入 `SecurityContextHolder`、统一安全层 JSON 错误响应、解析 `@CurrentUser` 参数 |
| `auth.config` | `SecurityConfiguration`、`AuthWebConfiguration` | 装配无状态 `SecurityFilterChain`（含路由授权、`@EnableMethodSecurity` 与 401/403 处理器）及 MVC 参数解析器 |
| `account.controller` / `account.service` | `AccountController`、`AccountService` | 实现 `GET /api/users/me`，通过 `@CurrentUser` 获取当前主体并返回 `UserProfile` |

## 关键安全约束

1. **避免过滤器重复注册**：`JwtAuthenticationFilter` 不标注 `@Component`，由 `SecurityConfiguration` 手动构造并挂载在 `UsernamePasswordAuthenticationFilter` 之前，确保每个请求仅执行一次。
2. **统一 `ApiResult` 错误契约**：过滤链执行在 `DispatcherServlet` 之前，认证异常与 401/403 统一通过 `SecurityErrorResponseWriter` 输出标准 `ApiResult` JSON，不返回 Spring Security 默认错误页。
3. **数据库权威校验 + 失败关闭（Fail-Closed）**：每次受保护请求均核对 Redis 撤销标记与 MySQL `ACTIVE` + `token_version`，并使用数据库最新全局角色；Redis 或 MySQL 故障时直接返回 `503 AUTH_STATE_UNAVAILABLE`。
4. **角色授权统一收口**：`/api/admin/**` 由 `SecurityFilterChain` 通过 `hasRole(RoleCode.PLATFORM_ADMIN)` 统一拦截，同时开启 `@EnableMethodSecurity` 支持方法级精细控制。

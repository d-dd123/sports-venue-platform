# user-service 用户登录接口流程图

本文描述 `POST /api/auth/sessions` 从 HTTP 请求校验、凭据验证、账号与角色读取到 Redis 会话创建及响应返回的完整设计流程。普通用户、已获批商家用户和平台管理员共用此登录入口；契约以 [user-service-v1.yaml](../../user-service/src/main/resources/static/openapi/user-service-v1.yaml) 为准。

## 主流程与异常路径

```mermaid
flowchart TD
    client["客户端发送 POST /api/auth/sessions"]
    controller["AuthSessionController 接收 JSON"]
    valid{"@Valid 请求校验通过？<br/>phone 11位数字 / password 8字符且<=72字节"}
    validationError["返回 HTTP 400<br/>ApiResult: VALIDATION_ERROR<br/>data = null，可含 details"]
    service["调用 AuthSessionService.login<br/>不开启 MySQL 写事务"]
    queryAccount["UserAccountMapper 按 phone 查询 user_account"]
    dbQueryOk{"数据库查询成功？"}
    accountFound{"账号存在？"}
    verifyPassword["PasswordHasher.matches 校验密码<br/>(BCrypt cost 10)"]
    passwordOk{"密码匹配？"}
    invalidCreds["抛出 InvalidCredentialsException"]
    checkStatus{"account_status == ACTIVE？"}
    disabledErr["抛出 AccountDisabledException"]
    queryRoles["查询有效全局角色<br/>user_role = ACTIVE 且 role = ACTIVE<br/>(不含 merchant_membership)"]
    rolesOk{"至少存在一个有效全局角色？"}
    authStateErr["抛出认证状态不可用异常"]
    createSession["复用 RefreshSessionService.create<br/>(userId, tokenVersion, roles)"]
    generateIds["生成全新独立 sid、32 字节随机 refresh token<br/>计算 refresh token SHA-256 摘要"]
    issueJwt["JwtTokenService.issue<br/>HS256 JWT，30 分钟<br/>含 iss/sub/aud/iat/exp/jti/sid/roles/ver"]
    redisWrite["Redis 写入三项（TTL 7 天）<br/>1. SET auth:session:{sid}<br/>2. SET auth:refresh:{refreshHash}<br/>3. SADD + EXPIRE auth:user-sessions:{userId}"]
    redisOk{"Redis 三项写入均成功？"}
    redisCompensate["尽力清理本次 session key、refresh key<br/>并从 user session 集合移除 sid"]
    redisError["抛出 RefreshSessionUnavailableException"]
    buildResult["构造 AuthResult<br/>user (UserProfile) + tokens (TokenPair)<br/>不含 password_hash"]
    response["Controller 返回 HTTP 200<br/>ApiResult: SUCCESS<br/>data.user + data.tokens，不含 traceId"]
    advice["ApiExceptionHandler 转换异常"]
    resp401["HTTP 401<br/>AUTH_INVALID_CREDENTIALS<br/>data = null（不透露是否已注册）"]
    resp403["HTTP 403<br/>ACCOUNT_DISABLED<br/>data = null"]
    resp503["HTTP 503<br/>AUTH_STATE_UNAVAILABLE<br/>data = null"]

    client --> controller --> valid
    valid -- 否 --> validationError
    valid -- 是 --> service --> queryAccount --> dbQueryOk
    dbQueryOk -- 否 --> authStateErr --> advice --> resp503
    dbQueryOk -- 是 --> accountFound
    accountFound -- 否 --> invalidCreds --> advice --> resp401
    accountFound -- 是 --> verifyPassword --> passwordOk
    passwordOk -- 否 --> invalidCreds
    passwordOk -- 是 --> checkStatus
    checkStatus -- 否 --> disabledErr --> advice --> resp403
    checkStatus -- 是 --> queryRoles --> rolesOk
    rolesOk -- 否 --> authStateErr
    rolesOk -- 是 --> createSession --> generateIds --> issueJwt --> redisWrite --> redisOk
    redisOk -- 否 --> redisCompensate --> redisError --> advice --> resp503
    redisOk -- 是 --> buildResult --> response
```

## 阶段与组件职责

| 阶段 | 负责组件 | 数据或副作用 |
|---|---|---|
| 请求校验 | `AuthSessionController`、Bean Validation | 校验 `LoginRequest`（`phone` 11 位数字、`password` 8 字符且 UTF-8 <= 72 字节）；失败直接 HTTP 400 |
| 账号读取 | `UserAccountMapper` | 按 `phone` 查询 `user_account`；纯读操作，不持有数据库写事务 |
| 密码校验 | `PasswordHasher`（新增 `matches` 方法） | 使用 BCrypt cost 10 校验，超过 72 UTF-8 字节直接判定不匹配 |
| 状态与角色校验 | `AuthSessionService`、`UserRoleMapper`、`RoleMapper` | 先验密码再判 `ACTIVE`，避免暴露被停用账号；仅查询 `assignment_status = ACTIVE` 且 `role_status = ACTIVE` 的全局角色 |
| 令牌与会话创建 | `RefreshSessionService`、`JwtTokenService` | 每次登录生成独立 `sid`（支持多端登录）；签发 30 分钟 HS256 JWT，Redis 保存 refresh token SHA-256 摘要与 7 天会话索引 |
| HTTP 响应 | `AuthSessionController`、`ApiResult` | 返回 HTTP 200 及 `ApiResult<AuthResult>`；不返回 `password_hash`、`traceId` |

普通登录不写 `admin_audit_log`，不查询 `merchant_membership`，也不跨服务调用 `venue-service`。

## 关键设计约束与边界说明

1. **先校验密码，再检查账号状态**
   - 账号不存在与密码错误统一返回 HTTP 401 `AUTH_INVALID_CREDENTIALS`，且响应文案不透露手机号是否已注册。
   - 若账号已停用（`DISABLED`）但输入了错误密码，仍返回 401；只有密码验证通过后才返回 HTTP 403 `ACCOUNT_DISABLED`，避免未认证请求探测被停用账号。
2. **不开启数据库写事务，避免长事务占连接**
   - 登录流程对 MySQL 仅做只读查询，之后存在 BCrypt CPU 计算与 Redis 网络写入，因此不加 `@Transactional` 写事务，避免长事务占用数据库连接池。
   - 若管理员在“查完账号状态 → 写入 Redis”的极短并发窗口内停用账号或变更角色，数据库已递增 `token_version`；新签发令牌携带旧 `ver`，在后续任意受保护接口鉴权或刷新令牌时会被数据库权威状态拦截并撤销。
3. **全局角色与商家权限边界**
   - 登录响应与 JWT `roles` 声明只包含有效全局角色（`USER`、`PLATFORM_ADMIN`），不包含商家 `OWNER` 成员关系；商家运营与订单范围由专门的成员授权接口单独裁决。
   - 若 `ACTIVE` 账号异常缺失任何有效全局角色，按 fail-closed 原则拒绝签发令牌并返回 503 `AUTH_STATE_UNAVAILABLE`。
4. **Redis 失败与异常映射**
   - Redis 写入三项任一失败时，`RefreshSessionService` 尽力清理已写入键并抛出 `RefreshSessionUnavailableException`，经 `ApiExceptionHandler` 统一返回 HTTP 503 `AUTH_STATE_UNAVAILABLE`。
   - 所有异常日志仅记录错误类型（及必要时的 `sid`），严禁输出明文密码、密码摘要、`accessToken`、`refreshToken` 或其摘要。
5. **多设备独立会话**
   - 每次登录生成全新的 `sid` 并加入 `auth:user-sessions:{userId}`，不会覆盖该用户其他已登录设备的会话；`auth:user-sessions:{userId}` 的 TTL 续期为 7 天，避免活跃用户的会话索引早于最新会话过期。

## 响应约定

- 成功：HTTP `200`，`ApiResult` 中 `code = "SUCCESS"`，`data` 包含 `user`（`userId` 以字符串序列化、`phone`、`nickname`、`accountStatus`、`roles`）和 `tokens`（`TokenPair`）。
- 参数无效：HTTP `400`，`code = "VALIDATION_ERROR"`，`data = null`，可含 `details`。
- 凭据无效：HTTP `401`，`code = "AUTH_INVALID_CREDENTIALS"`，`data = null`。
- 账号停用：HTTP `403`，`code = "ACCOUNT_DISABLED"`，`data = null`。
- 认证依赖不可用（MySQL / Redis 不可用或异常）：HTTP `503`，`code = "AUTH_STATE_UNAVAILABLE"`，`data = null`。

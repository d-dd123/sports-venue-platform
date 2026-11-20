# user-service 用户注册接口流程图

本文描述 `POST /api/users` 从 HTTP 请求到数据库提交、Redis 会话创建及响应返回的完整流程。实现入口为 `UserRegistrationController.register`；事务编排位于 `RegistrationService.register`。

## 主流程与异常路径

```mermaid
flowchart TD
    client[客户端发送 POST /api/users]
    controller[UserRegistrationController 接收 JSON]
    valid{"@Valid 请求校验通过？"}
    validationError[返回 HTTP 400<br/>ApiResult: VALIDATION_ERROR<br/>data = null，可含 details]
    service[调用 RegistrationService.register]
    txStart[开启 user-service MySQL 事务]
    roleQuery[RoleMapper 查询 role<br/>role_code = USER 且 role_status = ACTIVE]
    roleFound{"找到唯一 ACTIVE USER 角色？"}
    roleError[抛出 UserRoleUnavailableException]
    nickname{"请求是否提供 nickname？"}
    suppliedNickname[使用请求昵称]
    generatedNickname[SecureRandom 生成 4 字节<br/>拼为 用户 + 8 位小写十六进制<br/>共 10 个 Unicode code point]
    hash[PasswordHasher 使用 BCrypt cost 10<br/>生成 password_hash]
    buildAccount[构造 user_account<br/>ACTIVE、token_version = 0<br/>created_by / updated_by = NULL]
    insertAccount[UserAccountMapper.insert<br/>ASSIGN_ID 生成 user_id]
    accountInserted{"账号插入成功？"}
    phoneDuplicate{"是否为 uk_user_account_phone 冲突？"}
    phone409[抛出 PhoneAlreadyRegisteredException]
    dbError[抛出其他数据库异常]
    buildAssignment[构造 user_role<br/>user_id + role_id<br/>assignment_status = ACTIVE<br/>granted_by_user_id = NULL]
    insertAssignment[UserRoleMapper.insert]
    assignmentInserted{"角色分配插入成功？"}
    assignmentError[抛出异常，触发事务回滚]
    userView[构造 RegisteredUser<br/>不含 password_hash]
    authSession[RefreshSessionService.create]
    generateIds[生成 sid、32 字节随机 refresh token<br/>计算 refresh token SHA-256 摘要]
    jwt[JwtTokenService.issue<br/>HS256 JWT，30 分钟<br/>含 iss/sub/aud/iat/exp/jti/sid/roles/ver]
    redisSession["Redis SET auth:session:{sid}<br/>写 session JSON，TTL 7 天"]
    redisRefresh["Redis SET auth:refresh:{refreshHash}<br/>值为 sid，TTL 7 天"]
    redisIndex["Redis SADD auth:user-sessions:{userId}<br/>并设置索引 TTL 7 天"]
    redisOk{"Redis 三项写入均成功？"}
    redisCompensate[尽力删除本次 session key、refresh key<br/>从 user session 集合移除 sid]
    redisError[抛出 RefreshSessionUnavailableException<br/>注册事务回滚]
    registerSync[注册 TransactionSynchronization<br/>afterCompletion 非 COMMITTED 时清理本次 Redis 会话]
    buildResponse[构造 RegistrationAuthResult<br/>user + TokenPair]
    txCommit{"Spring 提交 MySQL 事务成功？"}
    commitCompensate[afterCompletion 执行 Redis 补偿删除<br/>数据库事务回滚]
    response[Controller 返回 HTTP 201<br/>ApiResult: SUCCESS<br/>data.user + data.tokens<br/>不含 traceId]
    advice[ApiExceptionHandler 转换异常]
    conflictResponse[HTTP 409<br/>USER_PHONE_TAKEN<br/>data = null]
    serverError[HTTP 500<br/>稳定业务错误码<br/>data = null]

    client --> controller --> valid
    valid -- 否 --> validationError
    valid -- 是 --> service --> txStart --> roleQuery --> roleFound
    roleFound -- 否 --> roleError --> advice --> serverError
    roleFound -- 是 --> nickname
    nickname -- 有 --> suppliedNickname --> hash
    nickname -- 省略或 null --> generatedNickname --> hash
    hash --> buildAccount --> insertAccount --> accountInserted
    accountInserted -- 是 --> buildAssignment --> insertAssignment --> assignmentInserted
    accountInserted -- 否 --> phoneDuplicate
    phoneDuplicate -- 是 --> phone409 --> advice --> conflictResponse
    phoneDuplicate -- 否 --> dbError --> advice --> serverError
    assignmentInserted -- 是 --> userView --> authSession --> generateIds --> jwt
    assignmentInserted -- 否 --> assignmentError --> advice --> serverError
    jwt --> redisSession --> redisRefresh --> redisIndex --> redisOk
    redisOk -- 否 --> redisCompensate --> redisError --> advice --> serverError
    redisOk -- 是 --> registerSync --> buildResponse --> txCommit
    txCommit -- 否 --> commitCompensate --> advice --> serverError
    txCommit -- 是 --> response
```

## 阶段与数据归属

| 阶段 | 负责组件 | 数据或副作用 |
|---|---|---|
| 请求校验 | `UserRegistrationController`、Bean Validation | 校验 phone、password、nickname；失败 HTTP 400，不进入 Service |
| 角色读取 | `RoleMapper` | 读取 user-service 本地 `role` 中唯一 ACTIVE 的 `USER` |
| 账号创建 | `UserAccountMapper` | 插入 `user_account`；手机号唯一约束负责并发防重 |
| 角色分配 | `UserRoleMapper` | 插入 `user_role`；与账号写入处于同一 MySQL 事务 |
| 令牌与会话 | `JwtTokenService`、`RefreshSessionService` | 签发 HS256 access token；Redis 保存 refresh token 摘要和 session 索引，TTL 为 7 天 |
| HTTP 响应 | `UserRegistrationController`、`ApiResult` | 事务成功后返回 HTTP 201 和 `ApiResult<RegistrationAuthResult>` |

普通注册不写 `admin_audit_log`。用户账号、全局角色和角色分配都归 user-service；不访问其他服务数据库。

## 错误与补偿说明

- 手机号格式、密码长度/UTF-8 字节上限或昵称规则不通过时，Bean Validation 在 Controller 调用 Service 前拒绝请求；返回 400，响应体为统一 `ApiResult`，`data` 为 null，可包含 `details`。
- `role` 中缺少 ACTIVE `USER` 角色时，抛出 `UserRoleUnavailableException`。此时未写账号，最终返回服务端错误。
- 两个并发请求使用同一手机号时，由 `uk_user_account_phone` 唯一约束裁决。Service 将该唯一键冲突转成 `PhoneAlreadyRegisteredException`，返回 409 `USER_PHONE_TAKEN`；其他数据库异常不伪装成手机号冲突。
- `user_account` 插入成功而 `user_role` 插入失败时，运行时异常使 MySQL 事务整体回滚，不留下无 USER 角色的账号。
- Redis 会话写入任一环节失败时，`RefreshSessionService` 尝试清理本次已写的键，然后抛出异常。异常向外传播使 MySQL 事务回滚；客户端收到服务端错误，不能收到注册成功或令牌响应。
- Redis 写入成功但 MySQL 最终提交失败时，Spring 的 `afterCompletion` 回调尝试清理本次 session、refresh 索引和用户索引成员。
- MySQL 与 Redis 不共享事务。进程在 Redis 写入后、MySQL 结果确定前突然终止时，回调可能无法运行；Redis TTL 提供最终清理。后续任何认证使用必须验证数据库账号状态和 `token_version`，不能单凭 Redis session 判定用户有效。
- 补偿删除自身也可能失败；当前实现记录错误类型和 `sid`，不记录 refresh token、JWT、密码、摘要或完整 Redis 异常。TTL 是最终兜底，不代表跨存储原子提交。

## 响应约定

成功返回 HTTP 201，响应体字段为 `code`、`message`、`data`；`data` 包含 `user` 与 `tokens`。响应不包含 `traceId`、明文密码或密码摘要。失败响应沿用同一 `ApiResult` 结构，`data` 为 `null`，HTTP 状态码按异常语义返回。

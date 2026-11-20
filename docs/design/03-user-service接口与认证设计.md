# user-service 接口与认证设计（v1.0）

## 1. 文档边界

本文承接 v1.0 的用户/权限边界和本轮确认的 JWT、资料范围决定。接口唯一契约为 [`user-service-v1.yaml`](../../user-service/src/main/resources/static/openapi/user-service-v1.yaml)，供 Apifox 导入和调试。OpenAPI YAML 是唯一接口定义，不再配置代码生成的 `/v3/api-docs` 或 Swagger UI。本文补充 YAML 难以表达的管理员初始化和失效策略，不重复定义路径与字段。

用户注册接口的实现流程、事务边界、Redis 会话创建及补偿路径见《[user-service 用户注册接口流程图](04-user-service用户注册接口流程图.md)》。

user-service 是登录账号、全局角色、商家成员授权关系和其审计数据的唯一所有者。不得提供商家主体资料或生命周期接口；merchant 主体由 venue-service 拥有。

## 2. 用户资料与昵称

- v1.0 账号资料只含手机号和昵称，不含头像、备用联系方式或 `user_profile` 表。昵称直接存于 `user_account.nickname VARCHAR(32) NOT NULL`。
- 昵称允许重复。输入需为 2 至 32 个 Unicode code point，仅允许 Unicode 字母、数字、下划线、连字符；首尾不做隐式修剪，非法空白直接拒绝。实现按 code point 计数，避免 Java UTF-16 `String.length()` 误判。
- 注册可不传昵称或传 null。user_id 生成后，系统以密码学安全随机源生成 8 个小写十六进制字符并加前缀 `用户`，例如 `用户a03f91c2`。该昵称为 10 个 Unicode code point（“用户”2个加8位十六进制字符），格式固定、可测；随机碰撞可接受，因为昵称不唯一。用户之后可修改昵称。
- 手机号是唯一登录标识。v1.0 只接受中国大陆 11 位数字，按原样规范化存储、比较和检查唯一性；不接受空格、连字符、国家码前缀或其他格式。用户变更手机号须提交当前密码，不使用短信验证；新手机号冲突时不更新。同值重试在验证当前密码后按成功 no-op 返回；实际更换成功后递增 `token_version` 并撤销该用户全部 Redis refresh sessions，使旧访问令牌和刷新令牌均失效。v1.0 管理接口不允许修改手机号。

## 3. JWT 与刷新/失效机制

### 已确认

- 认证采用 HS256 JWT 访问令牌，期限 30 分钟。访问令牌至少声明 `iss`、字符串 `sub`（user_id）、`aud`、`iat`、`exp`、`jti`、`sid`、`roles` 和 `ver`（账号 token_version）。签名密钥使用密码学安全随机值，只从本地未提交配置读取，仓库没有默认密钥。JWT 不携带商家主体状态或 merchant membership 列表；商家数据范围由 user-service 内部接口提供。
- 退出当前会话、账号停用及角色变更后必须让相应旧令牌失效。账号状态/角色授权以 user-service 数据为权威。
- `user_account.token_version` 是版本权威。受保护服务必须通过 user-service 内部授权校验确认账号 ACTIVE 且 JWT `ver` 等于数据库当前版本；不能只验 JWT 签名或依赖可能陈旧的 Redis 版本缓存。user-service 内部授权读取角色、账号状态和 token_version。
- Redis 保存 7 天 refresh session、refresh token 摘要、用户 session 索引和撤销标记，不保存 refresh token 明文，也不存账号/角色权威状态。Redis 状态不可用时，对依赖撤销/session 检查的认证和刷新请求失败关闭。
- `token_version` 是 user-service 数据库中的权威值。refresh session 的版本比较必须在签发新 token 前完成；账号停用或角色变更后，旧 refresh token 不能刷新为携带新 roles 的访问令牌。

### v1.0 已确认认证决策

- JWT 使用 HS256。访问令牌有效期为 30 分钟（`PT30M`）。签名密钥由密码学安全随机源生成，只从本地未提交配置读取；仓库不提供默认密钥，不在日志、文档示例或版本库中记录密钥。
- refresh token 使用高熵 opaque 值，有效期 7 天，存于 Redis session 并单次轮换；Redis 只保存 refresh token 摘要，不保存明文。轮换不延长 session 的绝对截止时间；旧令牌重放或轮换响应丢失时要求重新登录。当前通过 JSON 请求体传递 refresh token，便于 Swagger 与本地开发；浏览器持久化策略留到前端开发阶段决定，不阻塞后端接口实现。
- 密码至少 8 个字符，使用 BCrypt、cost 10。按 UTF-8 编码后超过 72 字节的密码必须拒绝；不得依赖 BCrypt 截断。明文密码和密码摘要均不得出现在响应或日志中。
- 登录手机号仅支持中国大陆 11 位数字，存储、查询及唯一性判断均使用该规范值。更换手机号时必须验证当前密码；实际更换成功后增加 `token_version` 并撤销该用户全部 refresh sessions，令既有访问及刷新令牌失效。同值请求为成功 no-op，不撤销会话。
- 服务间 `/internal/...` 接口使用单独注入的共享密钥请求头 `X-Service-Key`。不复用用户 JWT；密钥不提交到仓库，不在日志或错误响应中回显。用户授权状态仍以 user-service 数据库为权威。
- Redis 会话建议 key 空间：`auth:session:{sid}`、`auth:refresh:{tokenHash}`、`auth:user-sessions:{userId}`；账号索引仅用于批量撤销该用户的 refresh sessions。session 保存 user_id、签发时 token_version、绝对过期时间、当前 refresh 摘要及撤销状态。账号停用、角色变更、手机号变更均递增 `token_version` 并撤销该用户全部 session；刷新时必须读取数据库当前账号状态、角色及 token_version，只有账号 ACTIVE 且版本相同才签发新令牌。退出撤销当前 sid。

### 后续可升级项（非 v1.0 阻塞）

- 浏览器端 refresh token 的安全存储与 CSRF 配套策略，由前端接入阶段决定；后端当前契约使用 JSON body。
- 共享密钥请求头适用于本地简化服务间认证；需要更强身份隔离或密钥轮换时可升级为服务身份令牌或 mTLS，不属于首版实现范围。
- 密钥轮换、refresh session 跨设备管理、异常登录风控和更复杂的会话管理留给后续版本。

### 校验与令牌撤销

1. 访问令牌校验签名、issuer/audience、时间声明、`sid` session 未撤销及 `jti` 未撤销，再经 user-service 内部授权接口读取账号及当前角色；仅当账号 ACTIVE 且 `ver == user_account.token_version` 时授权。不能以 Redis 缓存值代替当前数据库版本。
2. 退出当前会话时撤销该 `sid` 的 refresh session，并将 sid 撤销标记保留到该会话最近签发访问令牌的最大 `exp`；同时撤销当前 `jti` 至其 `exp`。所有同 sid 的既有 access token 立即失效。重复退出无副作用；Redis 不可用时返回失败，不得报告退出成功。
3. 停用账号、改变全局角色分配或成功更换手机号时，在同一 user-service 数据库事务内更新账号/角色并递增 `token_version`。然后按 `auth:user-sessions:{userId}` 撤销该用户全部 Redis sessions。访问令牌授权还必须校验数据库当前版本，确保即使 Redis 撤销失败，旧 token 也不能通过 user-service 授权校验。账号重新启用不重置版本，旧 access token 和 refresh session 仍无效。角色变更不是公开 API；v1.0 管理员用户 API 不提供角色编辑。
4. 角色声明是签发时快照；版本变化使旧快照整体失效。商家成员关系不放 token，运营写入由 venue-service 校验当前成员关系及 merchant 主体状态；订单查询通过 user-service 一次取得完整可查询 merchant 范围。
5. 注册成功自动签发首组令牌。手机号变更要求验证当前密码；手机号实际改变时必须增加 `token_version` 并撤销该用户所有 sessions。同值 no-op 不增加版本、不撤销 session。

### Refresh token 版本检查

1. refresh session 记录创建时的 `user_id`、`token_version_at_issue`、`sid`、绝对过期时间和当前 refresh token 摘要。版本来自 user-service 数据库读取，不能由客户端提供。刷新先在 Redis 原子校验 session 未撤销/未过期且提交的 token 摘要是当前值，并将该 token 标记为已消费；同一 session 并发刷新最多一个成功。
2. 消费成功后，user-service 从数据库读取账号状态、当前 `token_version` 和当前全局角色。账号不存在、DISABLED、或 `token_version_at_issue != user_account.token_version` 时，拒绝签发（401 `AUTH_SESSION_STALE`），撤销整个 session family，并清除可用 refresh token。不得把 session 版本升级成当前版本，不得用旧 roles 快照重新签发；拒绝响应不返回新 token。
3. 只有版本相等且账号 ACTIVE 才签发新 access token，并旋转 refresh token；新 session 继续绑定同一个 token_version，角色集合取同次权威读取结果。数据库检查失败、Redis 原子消费结果未知或 Redis 不可用时失败关闭，不签发。
4. 角色变更和刷新同时发生时，以 user-service 对账号版本/角色读取与变更事务的数据库串行化顺序为裁决点。若变更先提交，刷新必因版本不符拒绝；若刷新先读到旧版本后角色变更提交，返回的旧版本 token 随即因 access 校验版本不符而不能用于新请求。正在执行且已通过授权检查的请求允许完成。

MySQL 和 Redis 不共享事务。刷新采用“先原子消费旧 refresh token，再查数据库；任何错误均不复活旧 token”的保守语义。若数据库暂时不可用，用户需要重新登录而不是重放旧 refresh token。集成测试覆盖角色变化后 refresh 被拒绝、并发刷新单胜、旧 token 重放、账号停用、Redis/数据库不可用和退出 jti。

### 接口共同约定

- 公开 user-service HTTP 路径使用 `/api`；服务间接口使用 `/internal`，通过 `X-Service-Key` 请求头校验独立共享密钥，不能用终端用户 bearer token 代替。JWT、refresh token、密码和密码摘要不得进入响应、普通日志或审计详情。
- 有响应体的成功和失败结果均使用 Java `ApiResult<T>` 对应结构：`code`、`message`、`data`，字段校验错误可带 `details`；失败时 `data=null`。业务码为稳定字符串且不重复 HTTP 状态码。204 无响应体。401 表示凭据/令牌无效或失效，403 表示身份有效但缺少角色权限，409 表示唯一值或状态冲突，503 表示认证/授权依赖不可用，未知内部错误使用 500。
- 注册由手机号唯一约束保证并发下至多创建一个账号；同手机号竞争失败返回 409。注册不承诺请求重放返回同一 token/session，结果不确定时应先登录。登录每次成功均创建独立 session。refresh token 单次消费且不支持幂等重放；消费后响应丢失则需重新登录。退出重复调用为幂等成功；手机号变更在凭证验证后允许同值成功 no-op；昵称、账号状态和成员状态采用赋值语义，设置为当前值不重复改变业务状态。
- 管理员成功变更与 `admin_audit_log` 在同一 user-service 数据库事务提交。审计记录操作者、目标、动作、结果、原因、时间和 trace_id，不保存密码或 token。内部成员创建必须带 `Idempotency-Key`；同键同请求返回原结果，同键异请求返回 409；内部状态重复赋值无副作用。
- 分页为一基页码，默认 `page=1`、`pageSize=20`，最大 100。手机号必须恰为 11 位 ASCII 数字；昵称长度按 Unicode code point 计数。密码按至少 8 个字符、最多 72 个 UTF-8 字节校验。

本节没有待评审的认证实现参数。浏览器刷新凭据存储策略属于前端接入阶段的后续决定，不阻塞当前后端契约实现。

## 4. 管理员初始化及维护权限

- 不提供公开 HTTP 管理员注册或默认密码。建议实现一次性受控本地 bootstrap 命令/运行模式：仅显式启用，检查不存在 ACTIVE 的 PLATFORM_ADMIN；无交互控制台时立即退出。
- 命令通过控制台读取手机号，使用不回显的密码提示读取密码；密码不得通过参数、环境变量、YAML 或日志传递。标准流程校验手机号、生成 user_id 和默认昵称、计算 BCrypt 摘要，在一个本地事务写 user_account、PLATFORM_ADMIN 的 user_role 及成功 admin_audit_log。审计用 `operator_user_id=NULL` 表示无人工操作账号，以 `action=BOOTSTRAP_PLATFORM_ADMIN`、`target_id=user_id`、结果、说明和 trace_id 记录受控初始化动作；不记录密码或密码摘要。失败审计在可写时另行记录且不泄露凭据。
- 初始化入口执行成功后关闭或移除；重复执行必须拒绝，不覆盖账号、不重置密码。平台管理员创建普通商家 owner 登录账号仍走受控管理流程，商家主体及审批由 venue-service 负责。
- 管理员可停用/启用账号及修改昵称；不能经用户管理 API 改密码、手机号、角色。每个成功管理操作写审计。USR-003 原要求的“管理员维护基础资料”范围可包含昵称，因此无冲突；如将来要开放其他资料字段，应单独修订需求和契约。

## 5. 分页与错误

- 列表使用一基 `page`，默认 1；`pageSize` 默认 20、最大 100。此为本轮确定值，适用于 user-service 用户列表，并供其他服务复用。
- 错误响应有稳定业务 `code`、安全可展示 `message` 和可选字段错误详情；统一响应不包含 `traceId`。登录对不存在手机号与密码错误统一返回凭证无效，避免账号枚举。凭证、JWT、refresh token、密码摘要不得回显。
- 只有商家成员绑定这种跨服务操作使用 `Idempotency-Key`；同键同请求返回原结果，同键不同请求返回冲突。注册的唯一手机号约束防止重复账号，但注册请求本身不保证响应级幂等；refresh token 单次轮换且不支持幂等重放。

## 6. v1.0 已确认决策与后续升级项

- 已确认的认证参数均作为当前接口和数据设计基线：HS256、30 分钟访问令牌、7 天 Redis 摘要 refresh session 单次轮换、BCrypt cost 10 及 8 字符/72 UTF-8 字节限制、中国大陆 11 位手机号、手机号变更后撤销全部会话，以及 `X-Service-Key` 内部共享密钥认证。
- 浏览器刷新凭据的安全存储策略是唯一留给前端开发阶段确定的事项；后端契约以 JSON body 传递 refresh token，不阻塞当前后端实现。
- 服务间共享密钥、单一 refresh session 机制和当前密钥配置方式满足本地开发与 v1.0 简化范围。服务身份令牌、mTLS、密钥轮换及跨设备会话管理是后续可升级项，不纳入首版实现。

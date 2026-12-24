# I-05：网关错误边界隔离、`/internal/**` 封堵生效、统一错误处理器与 `globalcors`

## 1. 解决的问题
1. **错误边界越界**：`GatewayAuthenticationFilter` 的 `.onErrorResume(...)` 包裹了含 `chain.filter(...)` 在内的整个响应式链，导致受保护接口在下游业务服务宕机、连接被拒、断连或超时时，全部被误报为 `503 AUTH_STATE_UNAVAILABLE（认证服务暂时不可用）`。
2. **`/internal/**` 封堵为死代码**：`InternalPathBlockFilter` 实现的是 `GlobalFilter`（仅命中网关路由后才执行），但网关路由表只配置了 `/api/**` 路由，外部访问 `/internal/**` 根本不会进入该过滤器，而是回落到 Spring Boot 默认 404 JSON。
3. **缺少统一 `ErrorWebExceptionHandler`**：路由未命中、公开接口下游连接失败、以及隔离 `GatewayAuthenticationFilter` 错误边界后暴露出的下游故障，均缺少网关级统一异常处理器，直接返回非 `ApiResult` 的默认 JSON 错误体。
4. **缺少 `globalcors` 配置**：未配置网关全局 CORS，独立域前端发起跨域 `OPTIONS` 预检请求会被网关或下游安全链拒绝，无法完成跨域预检。

## 2. 改造内容
- **隔离鉴权与转发的错误边界**：
  - [GatewayAuthenticationFilter.java](../../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayAuthenticationFilter.java#L106-L176) 将会话与授权核验抽离至 `resolveAuthorization(parsed)`，`.onErrorResume(...)` 仅包裹该核验步骤（失败返回 `503 AUTH_STATE_UNAVAILABLE`），而 `forwardAuthorized -> chain.filter(...)` 移到外层 `.flatMap(...)`，下游故障不再被吞为认证异常。
- **将 `/internal/**` 封堵改为 WebFlux `WebFilter`**：
  - [InternalPathBlockFilter.java](../../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/InternalPathBlockFilter.java) 改为实现 `WebFilter, Ordered`（`Ordered.HIGHEST_PRECEDENCE`），在路由匹配之前即拦截 `/internal` 与 `/internal/**`，统一输出 `403 FORBIDDEN` `ApiResult`。
- **新增网关全局异常处理器**：
  - 新增 [GatewayErrorWebExceptionHandler.java](../../../gateway-service/src/main/java/com/sportsvenue/gateway/filter/GatewayErrorWebExceptionHandler.java)（实现 `ErrorWebExceptionHandler, Ordered`，`@Order(-2)` 优先于默认 `-1`），将路由未命中（`404 NOT_FOUND`）、下游连接失败/断连（`502 BAD_GATEWAY`）、下游超时（`504 GATEWAY_TIMEOUT`）、服务不可用（`503 SERVICE_UNAVAILABLE`）及未预期异常（`500 INTERNAL_ERROR` + 路径/堆栈日志）统一转为 `ApiResult` JSON。
- **配置 `globalcors`**：
  - [gateway-service/application.yaml](../../../gateway-service/src/main/resources/application.yaml#L9-L29) 在 `spring.cloud.gateway.server.webflux.globalcors` 下启用 `/api/**` 跨域配置（默认放行 `http://localhost:*` 与 `http://127.0.0.1:*`，生产环境可通过配置覆写），预检 `OPTIONS` 在网关层直接闭环响应，不再透传下游。

## 3. 前后效果对比（本机网关 `127.0.0.1:8080` 实测）

| 实测请求 | 改造前 | 改造后 |
| :--- | :--- | :--- |
| `GET /internal/users/1/authorization` | `HTTP 404`（未触发封堵过滤器，默认错误体） | `HTTP 403` `{"code":"FORBIDDEN","message":"禁止通过网关访问内部接口","data":null}` |
| `GET /api/nonexistent/path` | `HTTP 404`（非 `ApiResult` 默认错误体） | `HTTP 404` `{"code":"NOT_FOUND","message":"请求的接口不存在","data":null}` |
| `OPTIONS /api/orders/me`（`Origin: http://localhost:5173`） | 预检被拒（`403` / 透传下游 `401`） | `HTTP 200` + `Access-Control-Allow-Origin: http://localhost:5173`、`Access-Control-Allow-Methods: GET,POST,PUT,PATCH,DELETE,OPTIONS` |
| `OPTIONS /api/orders/me`（非白名单 `Origin: https://evil.example.com`） | — | `HTTP 403`（拒绝非白名单来源） |
| 受保护接口遇下游宕机/超时 | 被 `GatewayAuthenticationFilter` 吞为 `503 AUTH_STATE_UNAVAILABLE` | 透出至 `GatewayErrorWebExceptionHandler`，按真实原因返回 `502 BAD_GATEWAY` / `504 GATEWAY_TIMEOUT` `ApiResult` |

## 4. 构建验证
- `mvn -o verify`：全 7 个 Maven 模块均 `BUILD SUCCESS`，重启 `gateway-service` 后 `/actuator/health` 返回 `{"status":"UP"}`。

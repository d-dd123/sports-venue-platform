# I-04：全局异常处理器补齐权限与标准 MVC 4xx 处理及 500 排障日志

## 1. 解决的问题
- `common` 模块的 `ApiExceptionHandler` 使用 `@ExceptionHandler(Exception.class)` 兜底，但未声明 `AccessDeniedException` 与多项标准 Spring MVC 4xx 异常处理器：
  1. `/api/merchant/orders/**` 未在 URL 过滤链做角色拦截，而是由 `MerchantOrderController` 上的 `@PreAuthorize("hasRole('MERCHANT')")` 校验；普通用户访问时在 `DispatcherServlet` 内抛出 `AuthorizationDeniedException`（继承自 `AccessDeniedException`），被 `@ExceptionHandler(Exception.class)` 截获并返回 HTTP **500** 而非 **403**。
  2. 缺少必选查询参数（`MissingServletRequestParameterException`，如 `GET /api/venues/{id}/availability` 缺 `businessDate`）、访问不存在的子路径（`NoResourceFoundException`）、使用错误 HTTP 方法（`HttpRequestMethodNotSupportedException`）或不支持的媒体类型（`HttpMediaTypeNotSupportedException`）均被兜底吞为 HTTP **500**。
  3. 兜底 500 分支仅打印 `exception.getClass().getSimpleName()`，无请求路径与异常堆栈，线上发生未预期 500 时无法定位。

## 2. 改造内容
- **新增最高优先级方法级安全异常处理器（与 `common.web` 解耦）**：
  - 新增 [SecurityApiExceptionHandler.java](../../../common/src/main/java/com/sportsvenue/common/auth/support/SecurityApiExceptionHandler.java)（`@RestControllerAdvice` + `@Order(Ordered.HIGHEST_PRECEDENCE)` + `implements Ordered`），由 [ServiceSecurityAutoConfiguration.java](../../../common/src/main/java/com/sportsvenue/common/auth/config/ServiceSecurityAutoConfiguration.java#L65-L69) 按条件自动装配；
  - 优先捕获 `AccessDeniedException` 返回 `403 FORBIDDEN`（与过滤链 `accessDeniedHandler` 文案及格式完全一致）及 `AuthenticationException` 返回 `401 AUTH_INVALID_TOKEN`，同时保持 `ApiExceptionHandler` 不强依赖 Spring Security。
- **补齐 `ApiExceptionHandler` 标准 MVC 4xx 处理与 500 排障日志**：
  - [ApiExceptionHandler.java](../../../common/src/main/java/com/sportsvenue/common/web/ApiExceptionHandler.java#L77-L202) 新增处理：
    - `MissingServletRequestParameterException` → `400 VALIDATION_ERROR`
    - `HandlerMethodValidationException` → `400 VALIDATION_ERROR`（防后续新增 Controller 漏标 `@Validated`）
    - `NoResourceFoundException` → `404 NOT_FOUND`
    - `HttpRequestMethodNotSupportedException` → `405 METHOD_NOT_ALLOWED`
    - `HttpMediaTypeNotSupportedException` → `415 UNSUPPORTED_MEDIA_TYPE`
  - 兜底 `handleUnexpected` 注入 `HttpServletRequest`，记录 `method`、`path`（仅 `getRequestURI()`，不打印查询串/请求头/请求体以防敏感信息泄露）、`errorType` 与完整异常堆栈 `exception`。

## 3. 前后行为对比

| 触发场景 | 改造前 | 改造后 |
| :--- | :--- | :--- |
| 普通用户访问 `GET /api/merchant/orders`（`@PreAuthorize` 拒绝） | `500 INTERNAL_ERROR` | `403 FORBIDDEN`（`ApiResult` 格式，与 URL 级权限拦截一致） |
| 漏传必选 query 参数（如 `GET /api/venues/{id}/availability`） | `500 INTERNAL_ERROR` | `400 VALIDATION_ERROR`（指明缺失参数名） |
| 已认证请求命中路由但子路径不存在（`NoResourceFoundException`） | `500 INTERNAL_ERROR` | `404 NOT_FOUND` |
| 错误 HTTP 方法（如 `POST /api/users/me`） | `500 INTERNAL_ERROR` | `405 METHOD_NOT_ALLOWED` |
| 不支持的 `Content-Type` | `500 INTERNAL_ERROR` | `415 UNSUPPORTED_MEDIA_TYPE` |
| 未预期 500 异常日志 | 仅打 `错误类型=NullPointerException`（无路径无堆栈） | 记录 `method`、`path`、`errorType` 与完整堆栈（不含敏感参数/头/体） |

## 4. 构建验证
- `mvn -o install -DskipTests` 与 `mvn -o verify`：全 7 个 Maven 模块（含 WebFlux 架构的 `gateway-service`）均 `BUILD SUCCESS`。

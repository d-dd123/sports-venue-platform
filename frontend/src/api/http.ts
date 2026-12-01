import axios, {
  AxiosError,
  type AxiosRequestConfig,
  type InternalAxiosRequestConfig,
} from 'axios';
import { appEnv } from '@/config/env';
import {
  ApiErrorCode,
  ApiRequestError,
  type ApiResult,
} from '@/types/api';
import type { StoredTokens } from '@/types/auth';
import {
  clearStoredTokens,
  isAccessTokenExpiringSoon,
  isRefreshTokenUsable,
  readStoredTokens,
} from '@/auth/tokenStorage';
import {
  refreshTokensOnce,
  registerTokenRefreshListener,
} from '@/auth/tokenRefreshCoordinator';

export interface HttpRequestConfig extends AxiosRequestConfig {
  /** 公开接口（如登录、注册）跳过附加 Authorization 头 */
  skipAuth?: boolean;
  /** 跳过过期自动刷新重试 */
  skipAutoRefresh?: boolean;
  /** 返回包含 HTTP 状态码与完整 ApiResult 的原始信封（用于处理 202 等非 SUCCESS 2xx 响应） */
  rawEnvelope?: boolean;
}

interface InternalHttpRequestConfig extends InternalAxiosRequestConfig {
  skipAuth?: boolean;
  skipAutoRefresh?: boolean;
  rawEnvelope?: boolean;
  _retried?: boolean;
}

interface AuthLifecycleHandlers {
  onTokensRefreshed?: (tokens: StoredTokens) => void;
  onSessionInvalidated?: (reason: string) => void;
}

let lifecycleHandlers: AuthLifecycleHandlers = {};
let handlingInvalidation = false;

export function registerAuthHandlers(handlers: AuthLifecycleHandlers): void {
  lifecycleHandlers = handlers;
  if (handlers.onTokensRefreshed) {
    registerTokenRefreshListener(handlers.onTokensRefreshed);
  }
}

function notifySessionInvalidated(reason: string): void {
  clearStoredTokens();
  if (handlingInvalidation) {
    return;
  }
  handlingInvalidation = true;
  try {
    lifecycleHandlers.onSessionInvalidated?.(reason);
  } finally {
    // 微任务后复位，允许后续重新登录后再次触发失效通知
    queueMicrotask(() => {
      handlingInvalidation = false;
    });
  }
}

function toApiRequestError(error: AxiosError<ApiResult<null>>): ApiRequestError {
  if (!error.response) {
    return new ApiRequestError({
      status: 0,
      code: ApiErrorCode.AUTH_STATE_UNAVAILABLE,
      message: error.code === 'ECONNABORTED' ? '请求超时，请稍后重试' : '网络连接失败，请检查后端服务是否可用',
      isNetworkError: true,
    });
  }
  const { status, data } = error.response;
  return new ApiRequestError({
    status,
    code: data?.code || ApiErrorCode.INTERNAL_ERROR,
    message: data?.message || `请求失败（HTTP ${status}）`,
    details: data?.details,
  });
}

const axiosInstance = axios.create({
  baseURL: appEnv.apiBaseUrl,
  timeout: appEnv.requestTimeoutMs,
  headers: {
    'Content-Type': 'application/json',
  },
});

axiosInstance.interceptors.request.use(async (rawConfig) => {
  const config = rawConfig as InternalHttpRequestConfig;
  if (config.skipAuth) {
    return config;
  }

  let tokens = readStoredTokens();

  // 主动预刷新：若 accessToken 临近过期（或本地已过期）且 refreshToken 仍可用，先同步轮换一次
  if (
    !config.skipAutoRefresh &&
    !config._retried &&
    tokens &&
    isAccessTokenExpiringSoon(tokens) &&
    isRefreshTokenUsable(tokens)
  ) {
    try {
      tokens = await refreshTokensOnce();
    } catch (refreshError) {
      // 401/400 说明会话已失效；503/网络错误保留现有 accessToken 尝试继续请求或交由响应拦截处理
      if (refreshError instanceof ApiRequestError && refreshError.status === 401) {
        notifySessionInvalidated(refreshError.message);
        return Promise.reject(refreshError);
      }
      tokens = readStoredTokens();
    }
  }

  if (tokens?.accessToken) {
    config.headers.set('Authorization', `Bearer ${tokens.accessToken}`);
  }

  return config;
});

axiosInstance.interceptors.response.use(
  (response) => {
    // 204 No Content（如退出接口 DELETE /api/auth/sessions/current）无响应体，直接放行
    if (response.status === 204) {
      return undefined as never;
    }

    const config = response.config as InternalHttpRequestConfig | undefined;
    const body = response.data as ApiResult<unknown> | undefined;
    if (config?.rawEnvelope) {
      return {
        status: response.status,
        result: body,
      } as never;
    }

    if (!body || body.code !== 'SUCCESS') {
      throw new ApiRequestError({
        status: response.status,
        code: body?.code || ApiErrorCode.INTERNAL_ERROR,
        message: body?.message || '服务返回了非预期的响应格式',
        details: body?.details,
      });
    }

    return body.data as never;
  },
  async (error: unknown) => {
    if (error instanceof ApiRequestError) {
      return Promise.reject(error);
    }
    if (!axios.isAxiosError(error)) {
      return Promise.reject(
        new ApiRequestError({
          status: 500,
          code: ApiErrorCode.INTERNAL_ERROR,
          message: '发生未知请求错误',
        }),
      );
    }

    const axiosError = error as AxiosError<ApiResult<null>>;
    const config = axiosError.config as InternalHttpRequestConfig | undefined;
    const apiError = toApiRequestError(axiosError);

    // 非认证类错误或公开接口直接向上抛出（如登录密码错误 401 AUTH_INVALID_CREDENTIALS）
    if (!config || config.skipAuth || apiError.status !== 401) {
      return Promise.reject(apiError);
    }

    // 受保护接口内的二次凭据校验失败（如更换手机号时当前密码错误 401 AUTH_INVALID_CREDENTIALS），
    // 不属于访问令牌/会话失效，直接抛给业务表单提示，不得清空本地会话。
    if (apiError.code === ApiErrorCode.AUTH_INVALID_CREDENTIALS) {
      return Promise.reject(apiError);
    }

    // AUTH_SESSION_STALE 表示会话已在服务端失效（已退出、账号停用、token_version 变更），刷新也无法恢复
    if (apiError.code === ApiErrorCode.AUTH_SESSION_STALE) {
      notifySessionInvalidated(apiError.message);
      return Promise.reject(apiError);
    }

    // 仅当访问令牌过期或无效（AUTH_INVALID_TOKEN）、尚未重试且本地仍有可用 refreshToken 时触发被动刷新
    const currentTokens = readStoredTokens();
    const canTryRefresh =
      !config.skipAutoRefresh &&
      !config._retried &&
      apiError.code === ApiErrorCode.AUTH_INVALID_TOKEN &&
      isRefreshTokenUsable(currentTokens);

    if (!canTryRefresh) {
      notifySessionInvalidated(apiError.message);
      return Promise.reject(apiError);
    }

    try {
      const refreshed = await refreshTokensOnce();
      config._retried = true;
      config.headers.set('Authorization', `Bearer ${refreshed.accessToken}`);
      return await axiosInstance.request(config);
    } catch (refreshError) {
      const normalized =
        refreshError instanceof ApiRequestError
          ? refreshError
          : new ApiRequestError({
              status: 401,
              code: ApiErrorCode.AUTH_SESSION_STALE,
              message: '登录状态已失效，请重新登录',
            });

      // 只有刷新本身明确因会话/凭据失效被拒（401/400）才清空状态并跳登录页；503/网络故障保留本地会话
      if (normalized.status === 401 || normalized.status === 400) {
        notifySessionInvalidated(normalized.message);
      }
      return Promise.reject(normalized);
    }
  },
);

/**
 * 统一强类型请求封装：自动解包后端 ApiResult<T>.data，并在 204 时返回 void。
 */
function sendRequest<T>(config: HttpRequestConfig): Promise<T> {
  // 响应拦截器已将 AxiosResponse<ApiResult<T>> 解包为 T（或 204 时的 undefined）
  return axiosInstance.request(config) as unknown as Promise<T>;
}

export const httpClient = {
  get<T>(url: string, config?: HttpRequestConfig): Promise<T> {
    return sendRequest<T>({ ...config, method: 'GET', url });
  },
  post<T>(url: string, data?: unknown, config?: HttpRequestConfig): Promise<T> {
    return sendRequest<T>({ ...config, method: 'POST', url, data });
  },
  postEnvelope<T>(
    url: string,
    data?: unknown,
    config?: HttpRequestConfig,
  ): Promise<{ status: number; result: ApiResult<T> }> {
    return sendRequest<{ status: number; result: ApiResult<T> }>({
      ...config,
      method: 'POST',
      url,
      data,
      rawEnvelope: true,
    });
  },
  patch<T>(url: string, data?: unknown, config?: HttpRequestConfig): Promise<T> {
    return sendRequest<T>({ ...config, method: 'PATCH', url, data });
  },
  put<T>(url: string, data?: unknown, config?: HttpRequestConfig): Promise<T> {
    return sendRequest<T>({ ...config, method: 'PUT', url, data });
  },
  delete<T = void>(url: string, config?: HttpRequestConfig): Promise<T> {
    return sendRequest<T>({ ...config, method: 'DELETE', url });
  },
};

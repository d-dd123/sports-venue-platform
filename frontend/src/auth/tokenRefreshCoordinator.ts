import axios, { AxiosError } from 'axios';
import { appEnv } from '@/config/env';
import {
  ApiErrorCode,
  ApiRequestError,
  type ApiResult,
} from '@/types/api';
import type { RefreshRequest, StoredTokens, TokenPair } from '@/types/auth';
import {
  clearStoredTokens,
  readStoredTokens,
  saveTokenPair,
} from '@/auth/tokenStorage';

/**
 * 独立的裸 Axios 实例：专用于调用 POST /api/auth/tokens/refresh，
 * 不挂载业务拦截器，防止递归刷新或死锁。
 */
const refreshHttpClient = axios.create({
  baseURL: appEnv.apiBaseUrl,
  timeout: appEnv.requestTimeoutMs,
  headers: {
    'Content-Type': 'application/json',
  },
});

let inflightRefresh: Promise<StoredTokens> | null = null;
let onTokensUpdatedHandler: ((tokens: StoredTokens) => void) | null = null;

export function registerTokenRefreshListener(listener: (tokens: StoredTokens) => void): void {
  onTokensUpdatedHandler = listener;
}

function normalizeRefreshFailure(error: unknown): ApiRequestError {
  if (error instanceof ApiRequestError) {
    return error;
  }
  if (axios.isAxiosError(error)) {
    const axiosErr = error as AxiosError<ApiResult<null>>;
    const status = axiosErr.response?.status ?? 0;
    const body = axiosErr.response?.data;
    if (status === 0 || !axiosErr.response) {
      return new ApiRequestError({
        status: 0,
        code: ApiErrorCode.AUTH_STATE_UNAVAILABLE,
        message: '网络连接异常，暂时无法刷新登录状态',
        isNetworkError: true,
      });
    }
    return new ApiRequestError({
      status,
      code: body?.code || ApiErrorCode.AUTH_SESSION_STALE,
      message: body?.message || '登录状态已失效，请重新登录',
      details: body?.details,
    });
  }
  return new ApiRequestError({
    status: 500,
    code: ApiErrorCode.INTERNAL_ERROR,
    message: '刷新令牌时发生异常',
  });
}

async function executeRefresh(): Promise<StoredTokens> {
  const currentTokens = readStoredTokens();
  if (!currentTokens?.refreshToken) {
    throw new ApiRequestError({
      status: 401,
      code: ApiErrorCode.AUTH_SESSION_STALE,
      message: '缺少有效的刷新令牌，请重新登录',
    });
  }

  const payload: RefreshRequest = {
    refreshToken: currentTokens.refreshToken,
  };

  try {
    const response = await refreshHttpClient.post<ApiResult<TokenPair>>(
      '/api/auth/tokens/refresh',
      payload,
    );
    const body = response.data;
    if (!body || body.code !== 'SUCCESS' || !body.data?.accessToken || !body.data?.refreshToken) {
      throw new ApiRequestError({
        status: response.status,
        code: body?.code || ApiErrorCode.AUTH_SESSION_STALE,
        message: body?.message || '刷新令牌响应异常',
      });
    }

    // 后端执行了单次轮换（旧 refreshToken 已作废），必须立刻持久化新双令牌
    const updated = saveTokenPair(body.data);
    onTokensUpdatedHandler?.(updated);
    return updated;
  } catch (error) {
    const apiError = normalizeRefreshFailure(error);
    // 401/400 说明当前 refreshToken 或会话已彻底失效，立即清理本地凭据
    if (apiError.status === 401 || apiError.status === 400) {
      clearStoredTokens();
    }
    throw apiError;
  }
}

/**
 * Single-Flight 并发刷新协调器：
 * 同一时刻多个并发请求触发刷新时共享同一个 Promise，只向后端发送一次 POST /api/auth/tokens/refresh，
 * 避免触发后端 Lua 脚本的单次消费并发冲突（CAS 失败误踢下线）。
 */
export function refreshTokensOnce(): Promise<StoredTokens> {
  if (!inflightRefresh) {
    inflightRefresh = executeRefresh().finally(() => {
      inflightRefresh = null;
    });
  }
  return inflightRefresh;
}

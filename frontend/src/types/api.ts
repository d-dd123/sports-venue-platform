/**
 * 对应后端 com.sportsvenue.common.response.ApiResult.FieldError
 */
export interface ApiFieldError {
  field: string;
  code: string;
  message?: string;
}

/**
 * 对应后端统一响应体 com.sportsvenue.common.response.ApiResult<T>
 * 204 响应不使用本结构。
 */
export interface ApiResult<T> {
  code: string;
  message: string;
  data: T;
  details?: ApiFieldError[];
}

export const ApiErrorCode = {
  VALIDATION_ERROR: 'VALIDATION_ERROR',
  INVALID_REQUEST: 'INVALID_REQUEST',
  AUTH_INVALID_CREDENTIALS: 'AUTH_INVALID_CREDENTIALS',
  AUTH_INVALID_TOKEN: 'AUTH_INVALID_TOKEN',
  AUTH_SESSION_STALE: 'AUTH_SESSION_STALE',
  ACCOUNT_DISABLED: 'ACCOUNT_DISABLED',
  USER_PHONE_TAKEN: 'USER_PHONE_TAKEN',
  FORBIDDEN: 'FORBIDDEN',
  AUTH_STATE_UNAVAILABLE: 'AUTH_STATE_UNAVAILABLE',
  INTERNAL_ERROR: 'INTERNAL_ERROR',
} as const;

export type ApiErrorCodeValue = (typeof ApiErrorCode)[keyof typeof ApiErrorCode] | string;

/**
 * 标准化前端 API 请求异常，统一封装 HTTP 状态码、后端稳定业务码和字段错误明细。
 */
export class ApiRequestError extends Error {
  readonly status: number;
  readonly code: ApiErrorCodeValue;
  readonly details?: ApiFieldError[];
  readonly isNetworkError: boolean;

  constructor(params: {
    message: string;
    status: number;
    code: ApiErrorCodeValue;
    details?: ApiFieldError[];
    isNetworkError?: boolean;
  }) {
    super(params.message);
    this.name = 'ApiRequestError';
    this.status = params.status;
    this.code = params.code;
    this.details = params.details;
    this.isNetworkError = Boolean(params.isNetworkError);
  }
}

export function isApiRequestError(error: unknown): error is ApiRequestError {
  return error instanceof ApiRequestError;
}

const rawTimeout = Number(import.meta.env.VITE_API_TIMEOUT_MS);

/**
 * 全局环境配置；所有接口基地址与超时时间均从 Vite 环境变量读取，避免硬编码后端地址。
 */
export const appEnv = {
  appTitle: import.meta.env.VITE_APP_TITLE?.trim() || '运动场馆预约与运营管理系统',
  apiBaseUrl: (import.meta.env.VITE_API_BASE_URL ?? '').trim().replace(/\/+$/, ''),
  requestTimeoutMs: Number.isFinite(rawTimeout) && rawTimeout > 0 ? rawTimeout : 10_000,
} as const;

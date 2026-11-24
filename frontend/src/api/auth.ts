import { httpClient } from '@/api/http';
import type { AuthResult, LoginRequest, RegisterRequest } from '@/types/auth';

export const authApi = {
  /** 注册普通用户并自动建立首个会话（HTTP 201） */
  register(payload: RegisterRequest): Promise<AuthResult> {
    return httpClient.post<AuthResult>('/api/users', payload, {
      skipAuth: true,
    });
  },

  /** 使用手机号与密码登录并创建新会话（HTTP 200） */
  login(payload: LoginRequest): Promise<AuthResult> {
    return httpClient.post<AuthResult>('/api/auth/sessions', payload, {
      skipAuth: true,
    });
  },

  /** 退出当前设备会话（HTTP 204 无响应体） */
  logout(): Promise<void> {
    return httpClient.delete<void>('/api/auth/sessions/current');
  },
};

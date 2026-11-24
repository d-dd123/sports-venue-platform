import { httpClient } from '@/api/http';
import type { UserProfile } from '@/types/auth';

export const accountApi = {
  /** 获取当前已认证用户的公开资料（HTTP 200） */
  getCurrentUser(): Promise<UserProfile> {
    return httpClient.get<UserProfile>('/api/users/me');
  },
};

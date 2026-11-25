import { httpClient } from '@/api/http';
import type {
  NicknameUpdateRequest,
  PhoneChangeRequest,
  UserProfile,
} from '@/types/auth';

export const accountApi = {
  /** 获取当前已认证用户的公开资料（HTTP 200） */
  getCurrentUser(): Promise<UserProfile> {
    return httpClient.get<UserProfile>('/api/users/me');
  },

  /** 修改当前已认证用户的昵称（HTTP 200） */
  updateNickname(payload: NicknameUpdateRequest): Promise<UserProfile> {
    return httpClient.patch<UserProfile>('/api/users/me/nickname', payload);
  },

  /** 验证当前密码后更换登录手机号（HTTP 200） */
  changePhone(payload: PhoneChangeRequest): Promise<UserProfile> {
    return httpClient.patch<UserProfile>('/api/users/me/phone', payload);
  },
};

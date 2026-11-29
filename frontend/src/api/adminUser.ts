import { httpClient } from '@/api/http';
import type {
  AccountStatusUpdateRequest,
  AdminUserQueryParams,
  PlatformAdminRoleUpdateRequest,
  UserAdmin,
} from '@/types/adminUser';
import type { NicknameUpdateRequest } from '@/types/auth';
import type { PageResult } from '@/types/merchant';

export const adminUserApi = {
  /** 平台管理员分页查询用户列表 */
  listAdminUsers(params?: AdminUserQueryParams): Promise<PageResult<UserAdmin>> {
    return httpClient.get<PageResult<UserAdmin>>('/api/admin/users', {
      params: {
        page: params?.page ?? 1,
        pageSize: params?.pageSize ?? 20,
        phone: params?.phone?.trim() || undefined,
        nickname: params?.nickname?.trim() || undefined,
        accountStatus: params?.accountStatus || undefined,
      },
    });
  },

  /** 平台管理员启用或停用用户账号 */
  updateUserStatus(
    userId: string,
    payload: AccountStatusUpdateRequest,
  ): Promise<UserAdmin> {
    return httpClient.patch<UserAdmin>(`/api/admin/users/${userId}/status`, payload);
  },

  /** 平台管理员修改用户昵称 */
  updateUserNickname(
    userId: string,
    payload: NicknameUpdateRequest,
  ): Promise<UserAdmin> {
    return httpClient.patch<UserAdmin>(`/api/admin/users/${userId}/profile`, payload);
  },

  /** 平台管理员授予或撤销 PLATFORM_ADMIN 角色 */
  setPlatformAdminRole(
    userId: string,
    payload: PlatformAdminRoleUpdateRequest,
  ): Promise<UserAdmin> {
    return httpClient.put<UserAdmin>(
      `/api/admin/users/${userId}/roles/platform-admin`,
      payload,
    );
  },
};

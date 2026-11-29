import type { AccountStatus, RoleCode } from '@/types/auth';

export type RoleAssignmentStatus = 'ACTIVE' | 'REVOKED';

export interface UserAdmin {
  userId: string;
  phone: string;
  nickname: string;
  accountStatus: AccountStatus;
  roles: RoleCode[];
  createdAt: string;
}

export interface AdminUserQueryParams {
  page?: number;
  pageSize?: number;
  phone?: string;
  nickname?: string;
  accountStatus?: AccountStatus | '';
}

export interface AccountStatusUpdateRequest {
  accountStatus: AccountStatus;
  reason: string;
}

export interface PlatformAdminRoleUpdateRequest {
  assignmentStatus: RoleAssignmentStatus;
  reason: string;
}

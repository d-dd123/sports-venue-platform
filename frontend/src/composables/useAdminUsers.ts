import { computed, onMounted, reactive, ref } from 'vue';
import { adminUserApi } from '@/api/adminUser';
import { formatFieldErrors, validateNicknameValue } from '@/auth/validation';
import { useAppToast } from '@/domain/portalTheme';
import { useAuthStore } from '@/stores/auth';
import type { RoleAssignmentStatus, UserAdmin } from '@/types/adminUser';
import { isApiRequestError } from '@/types/api';
import type { AccountStatus } from '@/types/auth';

export type AdminUserActionMode = 'DISABLE_USER' | 'ENABLE_USER' | 'GRANT_ADMIN' | 'REVOKE_ADMIN';

export const ADMIN_USER_ACTION_META: Record<
  AdminUserActionMode,
  {
    title: string;
    confirmText: string;
    tone: 'primary' | 'warning' | 'danger';
    impact: string;
    defaultReason: string;
    placeholder: string;
  }
> = {
  DISABLE_USER: {
    title: '停用用户账号',
    confirmText: '确认停用账号',
    tone: 'danger',
    impact: '停用后将立即递增该账号 token_version 使全端会话失效并拒绝后续登录，操作将写入平台管理员审计日志。',
    defaultReason: '',
    placeholder: '请说明停用账号的风控或违规原因（必填）',
  },
  ENABLE_USER: {
    title: '恢复启用用户账号',
    confirmText: '确认恢复启用',
    tone: 'primary',
    impact: '恢复启用后该账号可重新登录平台；相关记录将自动写入平台管理员审计日志。',
    defaultReason: '核验通过，恢复账号正常使用',
    placeholder: '请说明恢复启用依据',
  },
  GRANT_ADMIN: {
    title: '授予平台管理员角色',
    confirmText: '确认授予权限',
    tone: 'warning',
    impact: '授予后该账号将拥有平台审核、治理与用户权限管理能力，其当前会话将失效并需重新登录获取新权限。',
    defaultReason: '业务需要授予平台管理员权限',
    placeholder: '请说明授权依据（写入审计日志）',
  },
  REVOKE_ADMIN: {
    title: '撤销平台管理员角色',
    confirmText: '确认撤销权限',
    tone: 'danger',
    impact: '撤销后该账号立即失去平台管理权限且当前会话失效；系统受“最后一名启用中管理员保护”约束，不可撤销最后一位管理员。',
    defaultReason: '',
    placeholder: '请说明撤销管理员权限的原因（必填）',
  },
};

export function useAdminUsers() {
  const authStore = useAuthStore();
  const toast = useAppToast();

  const loading = ref(false);
  const loadError = ref('');
  const items = ref<UserAdmin[]>([]);
  const page = ref(1);
  const pageSize = ref(20);
  const total = ref(0);

  const filters = reactive<{
    phone: string;
    nickname: string;
    accountStatus: AccountStatus | '';
  }>({
    phone: '',
    nickname: '',
    accountStatus: '',
  });
  const phoneFilterError = ref('');

  // Edit nickname modal state
  const nicknameModalOpen = ref(false);
  const nicknameSubmitting = ref(false);
  const nicknameError = ref('');
  const nicknameFieldError = ref('');
  const nicknameTarget = ref<UserAdmin | null>(null);
  const nicknameValue = ref('');

  // Status / Admin Role modal state
  const actionModalOpen = ref(false);
  const actionSubmitting = ref(false);
  const actionError = ref('');
  const actionReasonError = ref('');
  const actionMode = ref<AdminUserActionMode>('DISABLE_USER');
  const actionTarget = ref<UserAdmin | null>(null);
  const actionReason = ref('');

  const hasActiveFilters = computed(() =>
    Boolean(filters.phone.trim() || filters.nickname.trim() || filters.accountStatus),
  );

  function isSelf(user: UserAdmin): boolean {
    return Boolean(authStore.user?.userId && user.userId === authStore.user.userId);
  }

  function isPlatformAdmin(user: UserAdmin): boolean {
    return user.roles.includes('PLATFORM_ADMIN');
  }

  async function fetchUsers(): Promise<void> {
    phoneFilterError.value = '';
    const trimmedPhone = filters.phone.trim();
    if (trimmedPhone && !/^[0-9]{1,11}$/.test(trimmedPhone)) {
      phoneFilterError.value = '手机号筛选仅支持 1 至 11 位数字';
      toast.warning(phoneFilterError.value);
      return;
    }

    loading.value = true;
    loadError.value = '';
    try {
      const result = await adminUserApi.listAdminUsers({
        page: page.value,
        pageSize: pageSize.value,
        phone: trimmedPhone,
        nickname: filters.nickname,
        accountStatus: filters.accountStatus,
      });
      items.value = result.items;
      total.value = result.total;
    } catch (error) {
      loadError.value = isApiRequestError(error) ? error.message : '加载用户账号列表失败，请重试';
    } finally {
      loading.value = false;
    }
  }

  function handleSearch(): void {
    page.value = 1;
    void fetchUsers();
  }

  function handleReset(): void {
    filters.phone = '';
    filters.nickname = '';
    filters.accountStatus = '';
    phoneFilterError.value = '';
    page.value = 1;
    void fetchUsers();
  }

  function handlePageChange(payload: { page: number; pageSize: number }): void {
    page.value = payload.page;
    pageSize.value = payload.pageSize;
    void fetchUsers();
  }

  function openNicknameModal(user: UserAdmin): void {
    nicknameTarget.value = user;
    nicknameValue.value = user.nickname;
    nicknameError.value = '';
    nicknameFieldError.value = '';
    nicknameModalOpen.value = true;
  }

  async function submitNickname(): Promise<void> {
    if (nicknameSubmitting.value || !nicknameTarget.value) return;
    nicknameError.value = '';
    nicknameFieldError.value = '';

    const validationErr = validateNicknameValue(nicknameValue.value, true);
    if (validationErr) {
      nicknameFieldError.value = validationErr;
      return;
    }

    nicknameSubmitting.value = true;
    try {
      await adminUserApi.updateUserNickname(nicknameTarget.value.userId, {
        nickname: nicknameValue.value.trim(),
      });
      toast.success('用户昵称已更新');
      nicknameModalOpen.value = false;
      await fetchUsers();
    } catch (error) {
      if (isApiRequestError(error)) {
        const detailText = formatFieldErrors(error.details);
        nicknameError.value = detailText ? `${error.message}：${detailText}` : error.message;
      } else {
        nicknameError.value = '修改用户昵称失败，请稍后重试';
      }
    } finally {
      nicknameSubmitting.value = false;
    }
  }

  function openActionModal(user: UserAdmin, mode: AdminUserActionMode): void {
    actionTarget.value = user;
    actionMode.value = mode;
    actionError.value = '';
    actionReasonError.value = '';
    actionReason.value = ADMIN_USER_ACTION_META[mode].defaultReason;
    actionModalOpen.value = true;
  }

  async function submitAction(): Promise<void> {
    if (actionSubmitting.value || !actionTarget.value) return;
    actionError.value = '';
    actionReasonError.value = '';

    const reason = actionReason.value.trim();
    if (!reason) {
      actionReasonError.value = '请输入操作说明（系统自动留档，不可为空白字符）';
      return;
    }
    if (reason.length > 256) {
      actionReasonError.value = '操作说明长度不能超过 256 个字符';
      return;
    }

    const targetUserId = actionTarget.value.userId;
    actionSubmitting.value = true;
    try {
      if (actionMode.value === 'DISABLE_USER' || actionMode.value === 'ENABLE_USER') {
        const accountStatus: AccountStatus =
          actionMode.value === 'DISABLE_USER' ? 'DISABLED' : 'ACTIVE';
        await adminUserApi.updateUserStatus(targetUserId, { accountStatus, reason });
        toast.success(accountStatus === 'DISABLED' ? '账号已停用并强制下线' : '账号已恢复启用');
      } else {
        const assignmentStatus: RoleAssignmentStatus =
          actionMode.value === 'GRANT_ADMIN' ? 'ACTIVE' : 'REVOKED';
        await adminUserApi.setPlatformAdminRole(targetUserId, { assignmentStatus, reason });
        toast.success(
          assignmentStatus === 'ACTIVE' ? '已授予平台管理员角色' : '已撤销平台管理员角色',
        );
      }
      actionModalOpen.value = false;
      await fetchUsers();
    } catch (error) {
      actionError.value = isApiRequestError(error) ? error.message : '操作失败，请稍后重试';
    } finally {
      actionSubmitting.value = false;
    }
  }

  onMounted(() => {
    void fetchUsers();
  });

  return {
    loading,
    loadError,
    items,
    page,
    pageSize,
    total,
    filters,
    phoneFilterError,
    hasActiveFilters,
    nicknameModalOpen,
    nicknameSubmitting,
    nicknameError,
    nicknameFieldError,
    nicknameTarget,
    nicknameValue,
    actionModalOpen,
    actionSubmitting,
    actionError,
    actionReasonError,
    actionMode,
    actionTarget,
    actionReason,
    isSelf,
    isPlatformAdmin,
    fetchUsers,
    handleSearch,
    handleReset,
    handlePageChange,
    openNicknameModal,
    submitNickname,
    openActionModal,
    submitAction,
  };
}

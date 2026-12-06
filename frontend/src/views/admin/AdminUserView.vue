<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { Edit, Refresh, Search } from '@element-plus/icons-vue';
import { adminUserApi } from '@/api/adminUser';
import { formatFieldErrors, requiredNicknameRules } from '@/auth/validation';
import { useAuthStore } from '@/stores/auth';
import type { RoleAssignmentStatus, UserAdmin } from '@/types/adminUser';
import { isApiRequestError } from '@/types/api';
import type { AccountStatus, RoleCode } from '@/types/auth';

type AdminUserActionMode = 'DISABLE_USER' | 'ENABLE_USER' | 'GRANT_ADMIN' | 'REVOKE_ADMIN';

const authStore = useAuthStore();

const loading = ref(false);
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

const nicknameDialogVisible = ref(false);
const nicknameSubmitting = ref(false);
const nicknameError = ref('');
const nicknameFormRef = ref<FormInstance>();
const nicknameTarget = ref<UserAdmin | null>(null);
const nicknameForm = reactive({
  nickname: '',
});

const nicknameRules: FormRules<typeof nicknameForm> = {
  nickname: requiredNicknameRules,
};

const actionDialogVisible = ref(false);
const actionSubmitting = ref(false);
const actionError = ref('');
const actionFormRef = ref<FormInstance>();
const actionMode = ref<AdminUserActionMode>('DISABLE_USER');
const actionTarget = ref<UserAdmin | null>(null);
const actionForm = reactive({
  reason: '',
});

const actionRules: FormRules<typeof actionForm> = {
  reason: [
    { required: true, message: '请输入操作说明（系统将自动记录）', trigger: ['blur', 'change'] },
    {
      validator: (_rule, value: string, callback) => {
        if (!value || !value.trim()) {
          callback(new Error('操作说明不能为空白字符'));
          return;
        }
        callback();
      },
      trigger: ['blur', 'change'],
    },
    { max: 256, message: '操作说明长度不能超过 256 个字符', trigger: ['blur', 'change'] },
  ],
};

const roleLabelMap: Record<RoleCode, { label: string; type: 'danger' | 'warning' | 'info' }> = {
  PLATFORM_ADMIN: { label: '平台管理员', type: 'danger' },
  MERCHANT: { label: '商家', type: 'warning' },
  USER: { label: '普通用户', type: 'info' },
};

const accountStatusMeta: Record<AccountStatus, { label: string; type: 'success' | 'info' }> = {
  ACTIVE: { label: '正常', type: 'success' },
  DISABLED: { label: '已停用', type: 'info' },
};

const actionMetaMap: Record<
  AdminUserActionMode,
  { title: string; confirmText: string; isDanger: boolean; defaultReason: string }
> = {
  DISABLE_USER: {
    title: '停用用户账号',
    confirmText: '确认停用',
    isDanger: true,
    defaultReason: '',
  },
  ENABLE_USER: {
    title: '恢复启用账号',
    confirmText: '确认启用',
    isDanger: false,
    defaultReason: '核验通过，恢复账号正常使用',
  },
  GRANT_ADMIN: {
    title: '授予平台管理员角色',
    confirmText: '确认授权',
    isDanger: false,
    defaultReason: '业务需要授予平台管理员权限',
  },
  REVOKE_ADMIN: {
    title: '撤销平台管理员角色',
    confirmText: '确认撤销',
    isDanger: true,
    defaultReason: '',
  },
};

const hasActiveFilters = computed(() =>
  Boolean(filters.phone.trim() || filters.nickname.trim() || filters.accountStatus),
);

function isSelf(user: UserAdmin): boolean {
  return Boolean(authStore.user?.userId && user.userId === authStore.user.userId);
}

function isPlatformAdmin(user: UserAdmin): boolean {
  return user.roles.includes('PLATFORM_ADMIN');
}

function formatDateTime(value?: string | null): string {
  if (!value) {
    return '-';
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

async function fetchUsers(): Promise<void> {
  const trimmedPhone = filters.phone.trim();
  if (trimmedPhone && !/^[0-9]{1,11}$/.test(trimmedPhone)) {
    ElMessage.warning('手机号筛选仅支持 1 至 11 位数字');
    return;
  }

  loading.value = true;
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
    ElMessage.error(isApiRequestError(error) ? error.message : '加载用户列表失败');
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
  page.value = 1;
  void fetchUsers();
}

function handlePageChange(nextPage: number): void {
  page.value = nextPage;
  void fetchUsers();
}

function handlePageSizeChange(nextSize: number): void {
  pageSize.value = nextSize;
  page.value = 1;
  void fetchUsers();
}

function openNicknameDialog(user: UserAdmin): void {
  nicknameTarget.value = user;
  nicknameForm.nickname = user.nickname;
  nicknameError.value = '';
  nicknameDialogVisible.value = true;
  void nextTick(() => {
    nicknameFormRef.value?.clearValidate();
  });
}

async function submitNickname(): Promise<void> {
  if (nicknameSubmitting.value || !nicknameFormRef.value || !nicknameTarget.value) {
    return;
  }
  nicknameError.value = '';
  const valid = await nicknameFormRef.value.validate().catch(() => false);
  if (!valid) {
    return;
  }

  nicknameSubmitting.value = true;
  try {
    await adminUserApi.updateUserNickname(nicknameTarget.value.userId, {
      nickname: nicknameForm.nickname,
    });
    ElMessage.success('用户昵称已更新');
    nicknameDialogVisible.value = false;
    await fetchUsers();
  } catch (error) {
    if (isApiRequestError(error)) {
      const detailText = formatFieldErrors(error.details);
      nicknameError.value = detailText ? `${error.message}：${detailText}` : error.message;
    } else {
      nicknameError.value = '修改昵称失败，请稍后重试';
    }
  } finally {
    nicknameSubmitting.value = false;
  }
}

function openActionDialog(user: UserAdmin, mode: AdminUserActionMode): void {
  actionTarget.value = user;
  actionMode.value = mode;
  actionError.value = '';
  actionForm.reason = actionMetaMap[mode].defaultReason;
  actionDialogVisible.value = true;
  void nextTick(() => {
    actionFormRef.value?.clearValidate();
  });
}

async function submitAction(): Promise<void> {
  if (actionSubmitting.value || !actionFormRef.value || !actionTarget.value) {
    return;
  }
  actionError.value = '';
  const valid = await actionFormRef.value.validate().catch(() => false);
  if (!valid) {
    return;
  }

  const reason = actionForm.reason.trim();
  const targetUserId = actionTarget.value.userId;
  actionSubmitting.value = true;
  try {
    if (actionMode.value === 'DISABLE_USER' || actionMode.value === 'ENABLE_USER') {
      const accountStatus: AccountStatus =
        actionMode.value === 'DISABLE_USER' ? 'DISABLED' : 'ACTIVE';
      await adminUserApi.updateUserStatus(targetUserId, { accountStatus, reason });
      ElMessage.success(accountStatus === 'DISABLED' ? '账号已停用' : '账号已恢复启用');
    } else {
      const assignmentStatus: RoleAssignmentStatus =
        actionMode.value === 'GRANT_ADMIN' ? 'ACTIVE' : 'REVOKED';
      await adminUserApi.setPlatformAdminRole(targetUserId, { assignmentStatus, reason });
      ElMessage.success(
        assignmentStatus === 'ACTIVE' ? '已授予平台管理员角色' : '已撤销平台管理员角色',
      );
    }
    actionDialogVisible.value = false;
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
</script>

<template>
  <div class="admin-users-page">
    <section class="svp-surface-card filter-card">
      <div class="header-row">
        <div>
          <h1 class="page-heading">用户管理</h1>
          <p class="page-subheading">
            检索平台注册用户账号，支持启停账号状态、维护用户昵称以及授予或撤销平台管理员权限
          </p>
        </div>
        <el-button :loading="loading" :icon="Refresh" @click="fetchUsers">刷新</el-button>
      </div>

      <div class="search-bar">
        <el-input
          v-model="filters.phone"
          maxlength="11"
          placeholder="手机号（1~11位数字）"
          clearable
          :prefix-icon="Search"
          class="search-input"
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        />
        <el-input
          v-model="filters.nickname"
          maxlength="32"
          placeholder="昵称关键词"
          clearable
          class="search-input"
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        />
        <el-select
          v-model="filters.accountStatus"
          placeholder="账号状态"
          style="width: 144px"
          @change="handleSearch"
        >
          <el-option label="全部状态" value="" />
          <el-option label="正常" value="ACTIVE" />
          <el-option label="已停用" value="DISABLED" />
        </el-select>

        <div class="search-actions">
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button v-if="hasActiveFilters" @click="handleReset">重置</el-button>
        </div>
      </div>
    </section>

    <section class="svp-surface-card table-card">
      <el-table v-loading="loading" :data="items" stripe style="width: 100%">
        <el-table-column label="用户 ID" min-width="180">
          <template #default="{ row }">
            <span class="mono-text">{{ (row as UserAdmin).userId }}</span>
          </template>
        </el-table-column>

        <el-table-column label="手机号" width="135">
          <template #default="{ row }">
            <span class="mono-text">{{ (row as UserAdmin).phone }}</span>
          </template>
        </el-table-column>

        <el-table-column label="昵称" min-width="165">
          <template #default="{ row }">
            <div class="nickname-cell">
              <span class="nickname-text">{{ (row as UserAdmin).nickname }}</span>
              <el-tag
                v-if="isSelf(row as UserAdmin)"
                size="small"
                type="primary"
                effect="light"
              >
                本人
              </el-tag>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="全局角色" min-width="210">
          <template #default="{ row }">
            <div class="roles-cell">
              <el-tag
                v-for="role in (row as UserAdmin).roles"
                :key="role"
                size="small"
                :type="roleLabelMap[role]?.type ?? 'info'"
                :effect="role === 'USER' ? 'plain' : 'light'"
              >
                {{ roleLabelMap[role]?.label ?? role }}
              </el-tag>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="账号状态" width="105">
          <template #default="{ row }">
            <el-tag
              size="small"
              :type="accountStatusMeta[(row as UserAdmin).accountStatus]?.type ?? 'info'"
              effect="light"
            >
              {{ accountStatusMeta[(row as UserAdmin).accountStatus]?.label ?? (row as UserAdmin).accountStatus }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="注册时间" width="180">
          <template #default="{ row }">
            <span class="time-text">{{ formatDateTime((row as UserAdmin).createdAt) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="250" align="right" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button
                link
                type="primary"
                :icon="Edit"
                @click="openNicknameDialog(row as UserAdmin)"
              >
                改昵称
              </el-button>

              <el-button
                v-if="(row as UserAdmin).accountStatus === 'ACTIVE'"
                link
                type="danger"
                :disabled="isSelf(row as UserAdmin)"
                :title="isSelf(row as UserAdmin) ? '不能停用当前登录的管理员账号' : undefined"
                @click="openActionDialog(row as UserAdmin, 'DISABLE_USER')"
              >
                停用
              </el-button>
              <el-button
                v-else
                link
                type="success"
                @click="openActionDialog(row as UserAdmin, 'ENABLE_USER')"
              >
                启用
              </el-button>

              <el-button
                v-if="isPlatformAdmin(row as UserAdmin)"
                link
                type="warning"
                :disabled="isSelf(row as UserAdmin) || (row as UserAdmin).accountStatus !== 'ACTIVE'"
                :title="
                  isSelf(row as UserAdmin)
                    ? '不能撤销自己的平台管理员角色'
                    : (row as UserAdmin).accountStatus !== 'ACTIVE'
                      ? '仅支持管理启用状态账号的角色'
                      : undefined
                "
                @click="openActionDialog(row as UserAdmin, 'REVOKE_ADMIN')"
              >
                撤销管理员
              </el-button>
              <el-button
                v-else
                link
                type="primary"
                :disabled="isSelf(row as UserAdmin) || (row as UserAdmin).accountStatus !== 'ACTIVE'"
                :title="
                  (row as UserAdmin).accountStatus !== 'ACTIVE'
                    ? '仅支持为启用状态账号授予平台管理员角色'
                    : undefined
                "
                @click="openActionDialog(row as UserAdmin, 'GRANT_ADMIN')"
              >
                设为管理员
              </el-button>
            </div>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无符合条件的用户账号" />
        </template>
      </el-table>

      <div v-if="total > 0" class="pagination-bar">
        <el-pagination
          :current-page="page"
          :page-size="pageSize"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="total, sizes, prev, pager, next"
          @current-change="handlePageChange"
          @size-change="handlePageSizeChange"
        />
      </div>
    </section>

    <!-- 修改用户昵称弹窗 -->
    <el-dialog
      v-model="nicknameDialogVisible"
      title="修改用户昵称"
      width="440px"
      :close-on-click-modal="false"
      :close-on-press-escape="!nicknameSubmitting"
      :show-close="!nicknameSubmitting"
      destroy-on-close
    >
      <div v-if="nicknameTarget" class="target-summary">
        <div><strong>用户 ID：</strong><span class="mono-text">{{ nicknameTarget.userId }}</span></div>
        <div><strong>手机号：</strong><span class="mono-text">{{ nicknameTarget.phone }}</span></div>
        <div><strong>当前昵称：</strong>{{ nicknameTarget.nickname }}</div>
      </div>

      <el-alert
        v-if="nicknameError"
        type="error"
        :title="nicknameError"
        show-icon
        :closable="false"
        class="dialog-alert"
      />

      <el-form
        ref="nicknameFormRef"
        :model="nicknameForm"
        :rules="nicknameRules"
        label-position="top"
        require-asterisk-position="right"
        @submit.prevent="submitNickname"
      >
        <el-form-item label="新昵称（2–32 个字符，支持中英文、数字、下划线和连字符）" prop="nickname">
          <el-input
            v-model="nicknameForm.nickname"
            maxlength="32"
            show-word-limit
            placeholder="请输入新昵称"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="nicknameSubmitting" @click="nicknameDialogVisible = false">
            取消
          </el-button>
          <el-button type="primary" :loading="nicknameSubmitting" @click="submitNickname">
            保存昵称
          </el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 账号启停 / 管理员角色授权弹窗 -->
    <el-dialog
      v-model="actionDialogVisible"
      :title="actionMetaMap[actionMode].title"
      width="460px"
      :close-on-click-modal="false"
      :close-on-press-escape="!actionSubmitting"
      :show-close="!actionSubmitting"
      destroy-on-close
    >
      <div v-if="actionTarget" class="target-summary">
        <div><strong>用户 ID：</strong><span class="mono-text">{{ actionTarget.userId }}</span></div>
        <div><strong>手机号：</strong><span class="mono-text">{{ actionTarget.phone }}</span></div>
        <div><strong>用户昵称：</strong>{{ actionTarget.nickname }}</div>
      </div>

      <el-alert
        type="info"
        show-icon
        :closable="false"
        title="操作生效后将使该账号当前登录状态立即失效，相关记录将自动留档"
        class="dialog-alert"
      />

      <el-alert
        v-if="actionError"
        type="error"
        :title="actionError"
        show-icon
        :closable="false"
        class="dialog-alert"
      />

      <el-form
        ref="actionFormRef"
        :model="actionForm"
        :rules="actionRules"
        label-position="top"
        require-asterisk-position="right"
      >
        <el-form-item label="操作说明（必填，系统自动记录）" prop="reason">
          <el-input
            v-model="actionForm.reason"
            type="textarea"
            :rows="3"
            maxlength="256"
            show-word-limit
            placeholder="请输入变更说明"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="actionSubmitting" @click="actionDialogVisible = false">
            取消
          </el-button>
          <el-button
            :type="actionMetaMap[actionMode].isDanger ? 'danger' : 'primary'"
            :loading="actionSubmitting"
            @click="submitAction"
          >
            {{ actionMetaMap[actionMode].confirmText }}
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.admin-users-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.filter-card,
.table-card {
  padding: 20px 24px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.header-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.page-heading {
  margin: 0;
  font-size: 20px;
  font-weight: 700;
  color: var(--svp-ink);
  letter-spacing: -0.01em;
}

.page-subheading {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--svp-text-muted);
}

.search-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
}

.search-input {
  width: 208px;
}

.search-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.nickname-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.nickname-text {
  font-weight: 500;
  color: var(--svp-text-primary);
}

.roles-cell {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.time-text {
  font-size: 12px;
  color: var(--svp-text-secondary);
}

.row-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  padding-top: 4px;
}

.target-summary {
  padding: 12px 16px;
  margin-bottom: 16px;
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-subtle);
  border: 1px solid var(--svp-border);
  font-size: 13px;
  line-height: 1.7;
  color: var(--svp-text-secondary);
}

.dialog-alert {
  margin-bottom: 16px;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}
</style>

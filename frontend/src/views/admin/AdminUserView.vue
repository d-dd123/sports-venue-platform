<script setup lang="ts">
import { computed } from 'vue';
import { Pencil, RefreshCw, Search, Users } from 'lucide-vue-next';
import {
  AppButton,
  AppDataTable,
  AppEmptyState,
  AppFilterBar,
  AppInlineAlert,
  AppInput,
  AppModal,
  AppPageHeader,
  AppSelect,
  AppTextarea,
  StatusBadge,
  type DataTableColumn,
  type SelectOption,
} from '@/components/ui';
import { ADMIN_USER_ACTION_META, useAdminUsers } from '@/composables/useAdminUsers';
import { ACCOUNT_STATUS_SPEC, ROLE_CODE_SPEC } from '@/domain/statusRegistry';
import type { UserAdmin } from '@/types/adminUser';
import type { AccountStatus } from '@/types/auth';
import { formatDateTime } from '@/utils/formatters';

const {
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
} = useAdminUsers();

const accountStatusOptions: SelectOption<AccountStatus | ''>[] = [
  { label: '全部状态', value: '' },
  { label: '正常', value: 'ACTIVE' },
  { label: '已停用', value: 'DISABLED' },
];

const columns: DataTableColumn[] = [
  { key: 'userId', label: '用户 ID', minWidth: '188px', fixed: 'left', numeric: true },
  { key: 'phone', label: '登录手机号', width: '136px', numeric: true },
  { key: 'nickname', label: '用户昵称', minWidth: '175px' },
  { key: 'roles', label: '全局角色', minWidth: '205px' },
  { key: 'accountStatus', label: '账号状态', width: '112px' },
  { key: 'createdAt', label: '注册时间', width: '175px', numeric: true },
  { key: 'actions', label: '治理操作', width: '248px', fixed: 'right', align: 'right' },
];

const activeActionMeta = computed(() => ADMIN_USER_ACTION_META[actionMode.value]);
</script>

<template>
  <div class="space-y-4">
    <AppPageHeader
      title="用户账号与权限治理"
      subtitle="检索全平台注册账号，支持维护用户昵称、启停账号登录状态以及授予或撤销平台管理员权限（全操作自动写入审计日志）"
    >
      <template #badge>
        <StatusBadge :label="`共 ${total} 位用户`" tone="neutral" :show-dot="false" compact />
      </template>
      <template #actions>
        <AppButton variant="secondary" size="sm" :loading="loading" @click="fetchUsers">
          <template #icon>
            <RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
          </template>
          刷新
        </AppButton>
      </template>
    </AppPageHeader>

    <!-- Compact Multi-Filter Bar -->
    <AppFilterBar
      :loading="loading"
      :show-reset="hasActiveFilters"
      @search="handleSearch"
      @reset="handleReset"
    >
      <div class="w-[216px]">
        <AppInput
          v-model="filters.phone"
          placeholder="手机号（1–11 位数字）"
          :maxlength="11"
          size="sm"
          numeric
          clearable
          :error="phoneFilterError"
          @update:model-value="phoneFilterError = ''"
          @enter="handleSearch"
        >
          <template #prefix>
            <Search class="h-3.5 w-3.5 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
          </template>
        </AppInput>
      </div>

      <div class="w-[200px]">
        <AppInput
          v-model="filters.nickname"
          placeholder="昵称关键词"
          :maxlength="32"
          size="sm"
          clearable
          @enter="handleSearch"
        />
      </div>

      <div class="w-[144px]">
        <AppSelect
          :model-value="filters.accountStatus"
          :options="accountStatusOptions"
          placeholder="账号状态"
          size="sm"
          @update:model-value="(val) => { filters.accountStatus = (val as AccountStatus | '') || ''; handleSearch(); }"
        />
      </div>
    </AppFilterBar>

    <!-- Users Governance DataTable -->
    <section class="rounded-card border border-border-subtle bg-surface overflow-hidden">
      <AppDataTable
        :columns="columns"
        :rows="items"
        :loading="loading"
        :error="loadError"
        row-key="userId"
        min-table-width="1160px"
        :page="page"
        :page-size="pageSize"
        :total="total"
        :page-size-options="[10, 20, 50]"
        @retry="fetchUsers"
        @page-change="handlePageChange"
      >
        <template #cell-userId="{ row }">
          <span class="font-mono-code text-xs text-ink">
            {{ (row as UserAdmin).userId }}
          </span>
        </template>

        <template #cell-phone="{ row }">
          <span class="font-medium text-ink num-tabular">
            {{ (row as UserAdmin).phone }}
          </span>
        </template>

        <template #cell-nickname="{ row }">
          <div class="flex items-center gap-1.5 min-w-0">
            <span class="font-medium text-ink truncate">
              {{ (row as UserAdmin).nickname }}
            </span>
            <StatusBadge
              v-if="isSelf(row as UserAdmin)"
              label="本人"
              tone="info"
              :show-dot="false"
              compact
            />
          </div>
        </template>

        <template #cell-roles="{ row }">
          <div class="flex flex-wrap items-center gap-1.5">
            <StatusBadge
              v-for="role in (row as UserAdmin).roles"
              :key="role"
              :spec="ROLE_CODE_SPEC[role]"
              compact
            />
          </div>
        </template>

        <template #cell-accountStatus="{ row }">
          <StatusBadge
            :spec="ACCOUNT_STATUS_SPEC[(row as UserAdmin).accountStatus]"
            compact
          />
        </template>

        <template #cell-createdAt="{ row }">
          <span class="text-xs text-ink-secondary num-tabular">
            {{ formatDateTime((row as UserAdmin).createdAt) }}
          </span>
        </template>

        <template #cell-actions="{ row }">
          <div class="flex items-center justify-end gap-2.5">
            <button
              type="button"
              class="inline-flex items-center gap-1 text-xs font-medium text-brand hover:underline"
              @click="openNicknameModal(row as UserAdmin)"
            >
              <Pencil class="h-3 w-3" :stroke-width="1.5" aria-hidden="true" />
              <span>改昵称</span>
            </button>

            <button
              v-if="(row as UserAdmin).accountStatus === 'ACTIVE'"
              type="button"
              :disabled="isSelf(row as UserAdmin)"
              :title="isSelf(row as UserAdmin) ? '不能停用当前登录的管理员账号' : undefined"
              class="text-xs font-medium text-status-danger-text hover:underline disabled:text-ink-disabled disabled:no-underline"
              @click="openActionModal(row as UserAdmin, 'DISABLE_USER')"
            >
              停用
            </button>
            <button
              v-else
              type="button"
              class="text-xs font-medium text-status-success-text hover:underline"
              @click="openActionModal(row as UserAdmin, 'ENABLE_USER')"
            >
              启用
            </button>

            <button
              v-if="isPlatformAdmin(row as UserAdmin)"
              type="button"
              :disabled="isSelf(row as UserAdmin) || (row as UserAdmin).accountStatus !== 'ACTIVE'"
              :title="
                isSelf(row as UserAdmin)
                  ? '不能撤销自己的平台管理员角色'
                  : (row as UserAdmin).accountStatus !== 'ACTIVE'
                    ? '仅支持管理启用状态账号的角色'
                    : undefined
              "
              class="text-xs font-medium text-status-warning-text hover:underline disabled:text-ink-disabled disabled:no-underline"
              @click="openActionModal(row as UserAdmin, 'REVOKE_ADMIN')"
            >
              撤销管理员
            </button>
            <button
              v-else
              type="button"
              :disabled="isSelf(row as UserAdmin) || (row as UserAdmin).accountStatus !== 'ACTIVE'"
              :title="
                (row as UserAdmin).accountStatus !== 'ACTIVE'
                  ? '仅支持为启用状态账号授予平台管理员角色'
                  : undefined
              "
              class="text-xs font-medium text-brand hover:underline disabled:text-ink-disabled disabled:no-underline"
              @click="openActionModal(row as UserAdmin, 'GRANT_ADMIN')"
            >
              设为管理员
            </button>
          </div>
        </template>

        <template #empty>
          <AppEmptyState
            title="暂无符合条件的用户账号"
            description="请检查手机号或昵称关键词，或清空筛选条件查看全量用户。"
            compact
          >
            <template #icon>
              <Users class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
            </template>
            <template v-if="hasActiveFilters" #actions>
              <AppButton variant="secondary" size="sm" @click="handleReset">
                重置筛选条件
              </AppButton>
            </template>
          </AppEmptyState>
        </template>
      </AppDataTable>
    </section>

    <!-- Edit User Nickname Modal -->
    <AppModal
      v-model:open="nicknameModalOpen"
      title="修改用户昵称"
      :subtitle="nicknameTarget ? `用户 ID: ${nicknameTarget.userId}` : ''"
      width="sm"
      :busy="nicknameSubmitting"
    >
      <form id="admin-user-nickname-form" class="space-y-4" novalidate @submit.prevent="submitNickname">
        <div
          v-if="nicknameTarget"
          class="rounded-card border border-border-subtle bg-surface-subtle px-4 py-3 text-xs space-y-1 text-ink-secondary"
        >
          <div>
            <span class="text-ink-muted">登录手机号：</span>
            <span class="font-medium text-ink num-tabular">{{ nicknameTarget.phone }}</span>
          </div>
          <div>
            <span class="text-ink-muted">当前昵称：</span>
            <span class="font-medium text-ink">{{ nicknameTarget.nickname }}</span>
          </div>
        </div>

        <AppInlineAlert v-if="nicknameError" tone="danger" compact :description="nicknameError" />

        <AppInput
          id="au-nickname"
          v-model="nicknameValue"
          label="新昵称"
          placeholder="请输入 2–32 位新昵称"
          hint="支持中英文、数字、下划线和连字符，保存后立即生效"
          :maxlength="32"
          :error="nicknameFieldError"
          required
          @update:model-value="nicknameFieldError = ''"
        />
      </form>

      <template #footer>
        <AppButton variant="ghost" :disabled="nicknameSubmitting" @click="nicknameModalOpen = false">
          取消
        </AppButton>
        <AppButton
          type="submit"
          form="admin-user-nickname-form"
          variant="primary"
          :loading="nicknameSubmitting"
        >
          保存昵称
        </AppButton>
      </template>
    </AppModal>

    <!-- Account Status / Platform Admin Role Modal -->
    <AppModal
      v-model:open="actionModalOpen"
      :title="activeActionMeta.title"
      :subtitle="actionTarget ? `${actionTarget.nickname}（${actionTarget.phone}）` : ''"
      width="sm"
      :busy="actionSubmitting"
    >
      <form id="admin-user-action-form" class="space-y-4" novalidate @submit.prevent="submitAction">
        <div
          v-if="actionTarget"
          class="rounded-card border border-border-subtle bg-surface-subtle px-4 py-3 text-xs space-y-1 text-ink-secondary"
        >
          <div>
            <span class="text-ink-muted">用户 ID：</span>
            <span class="font-mono-code text-ink">{{ actionTarget.userId }}</span>
          </div>
          <div>
            <span class="text-ink-muted">登录手机号：</span>
            <span class="font-medium text-ink num-tabular">{{ actionTarget.phone }}</span>
          </div>
          <div>
            <span class="text-ink-muted">当前昵称：</span>
            <span class="font-medium text-ink">{{ actionTarget.nickname }}</span>
          </div>
        </div>

        <AppInlineAlert
          :tone="
            activeActionMeta.tone === 'danger'
              ? 'danger'
              : activeActionMeta.tone === 'warning'
                ? 'warning'
                : 'info'
          "
          compact
          :description="activeActionMeta.impact"
        />

        <AppInlineAlert v-if="actionError" tone="danger" compact :description="actionError" />

        <AppTextarea
          id="au-action-reason"
          v-model="actionReason"
          label="操作说明（必填，自动记入审计日志）"
          :placeholder="activeActionMeta.placeholder"
          :rows="3"
          :maxlength="256"
          show-count
          required
          :error="actionReasonError"
          @update:model-value="actionReasonError = ''"
        />
      </form>

      <template #footer>
        <AppButton variant="ghost" :disabled="actionSubmitting" @click="actionModalOpen = false">
          取消
        </AppButton>
        <AppButton
          type="submit"
          form="admin-user-action-form"
          :variant="activeActionMeta.tone === 'danger' ? 'danger' : 'primary'"
          :loading="actionSubmitting"
        >
          {{ activeActionMeta.confirmText }}
        </AppButton>
      </template>
    </AppModal>
  </div>
</template>

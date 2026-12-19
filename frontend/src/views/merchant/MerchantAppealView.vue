<script setup lang="ts">
import {
  Building2,
  Eye,
  RefreshCw,
  RotateCcw,
  ShieldAlert,
  Store,
} from 'lucide-vue-next';
import {
  AppButton,
  AppDataTable,
  AppDrawer,
  AppFilterBar,
  AppPageHeader,
  AppSelect,
  StatusBadge,
  type DataTableColumn,
} from '@/components/ui';
import { AuditTimeline, GovernanceAppealModalV2 } from '@/components/v2';
import {
  APPEAL_STATUS_OPTIONS,
  APPEAL_TARGET_OPTIONS,
  resolveAppealConclusionText,
  useMerchantAppeals,
} from '@/composables/useMerchantAppeals';
import {
  APPEAL_STATUS_SPEC,
  APPEAL_TARGET_TYPE_LABEL,
  MERCHANT_STATUS_SPEC,
  VENUE_STATUS_SPEC,
} from '@/domain/statusRegistry';
import type { GovernanceAppealSummary } from '@/types/appeal';
import { formatDateTime } from '@/utils/formatters';

const {
  merchantStore,
  loading,
  errorMessage,
  items,
  page,
  pageSize,
  total,
  targetTypeFilter,
  statusFilter,
  forcedOfflineVenues,
  isMerchantDisabled,
  hasPendingMerchantAppeal,
  hasActiveFilters,
  appealModalOpen,
  modalTargetType,
  modalTargetName,
  modalVenueId,
  modalGovernanceReason,
  detailDrawerOpen,
  selectedAppeal,
  selectedAppealTimeline,
  hasPendingVenueAppeal,
  refreshAll,
  handleFilterChange,
  handleResetFilters,
  handlePageChange,
  openMerchantAppeal,
  openVenueAppeal,
  canResubmitRejected,
  handleResubmitRejected,
  openAppealDetail,
  goToVenue,
  handleAppealSubmitted,
} = useMerchantAppeals();

const columns: DataTableColumn[] = [
  { key: 'target', label: '申诉对象', minWidth: '215px', fixed: 'left' },
  { key: 'content', label: '原治理原因与整改说明', minWidth: '300px' },
  { key: 'status', label: '审核状态', width: '132px' },
  { key: 'review', label: '平台处理结论', minWidth: '220px' },
  { key: 'createdAt', label: '提交时间', width: '160px', numeric: true },
  { key: 'actions', label: '操作', width: '176px', fixed: 'right', align: 'right' },
];
</script>

<template>
  <div class="space-y-5">
    <AppPageHeader
      title="治理申诉记录"
      subtitle="核对商家主体与场馆当前治理状态，提交整改申诉并追踪平台完整处理轨迹"
    >
      <template #actions>
        <AppButton variant="secondary" size="md" :loading="loading" @click="refreshAll">
          <template #icon>
            <RefreshCw class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
          </template>
          刷新状态
        </AppButton>
      </template>
    </AppPageHeader>

    <!-- Compact Deduplicated Governance Status Panel (never duplicates top red alert box) -->
    <section
      class="rounded-card border border-border-subtle bg-surface"
      aria-label="当前治理对象状态"
    >
      <div class="flex items-center justify-between border-b border-border-subtle px-5 py-3">
        <div class="flex items-center gap-2 text-xs font-semibold text-ink">
          <ShieldAlert class="h-4 w-4 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
          <span>当前主体与受限场馆概览</span>
        </div>
        <span class="text-xs text-ink-muted num-tabular">
          受限场馆 {{ forcedOfflineVenues.length }} 家
        </span>
      </div>

      <div class="divide-y divide-border-subtle">
        <!-- Merchant Entity Row -->
        <div class="flex items-center justify-between gap-4 px-5 py-3.5">
          <div class="flex items-center gap-3 min-w-0">
            <span class="flex h-8 w-8 shrink-0 items-center justify-center rounded-control border border-border-subtle bg-surface-subtle text-ink-secondary">
              <Store class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
            </span>
            <div class="min-w-0 space-y-0.5">
              <div class="flex items-center gap-2">
                <span class="text-sm font-semibold text-ink truncate">
                  {{ merchantStore.profile?.businessName || '当前认证商家' }}
                </span>
                <StatusBadge
                  :spec="
                    MERCHANT_STATUS_SPEC[merchantStore.profile?.merchantStatus || 'ACTIVE']
                  "
                  compact
                />
              </div>
              <p class="text-xs text-ink-secondary truncate">
                <template v-if="isMerchantDisabled">
                  主体停用期间所有经营写操作受限，请提交整改说明申请恢复主体资格。
                </template>
                <template v-else>
                  商家主体正常合作；如名下有场馆被强制下架，可直接发起场馆整改申诉。
                </template>
              </p>
            </div>
          </div>

          <div v-if="isMerchantDisabled" class="flex items-center gap-2 shrink-0">
            <StatusBadge
              v-if="hasPendingMerchantAppeal"
              label="恢复申诉审核中"
              tone="warning"
              show-dot
            />
            <AppButton v-else variant="danger" size="sm" @click="openMerchantAppeal">
              提交主体恢复申诉
            </AppButton>
          </div>
        </div>

        <!-- Forced-Offline Venues Rows -->
        <div
          v-for="venue in forcedOfflineVenues"
          :key="venue.venueId"
          class="flex items-center justify-between gap-4 px-5 py-3.5 bg-surface-subtle/40"
        >
          <div class="flex items-start gap-3 min-w-0">
            <span class="mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-control border border-status-danger-border bg-status-danger-bg text-status-danger-text">
              <Building2 class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
            </span>
            <div class="min-w-0 space-y-1">
              <div class="flex items-center gap-2">
                <span class="text-sm font-semibold text-ink truncate">{{ venue.venueName }}</span>
                <StatusBadge :spec="VENUE_STATUS_SPEC.FORCED_OFFLINE" compact />
              </div>
              <p class="text-xs text-status-danger-text line-clamp-2">
                下架原因：{{ venue.statusReason || '平台已强制下架，请完成整改后提交申诉' }}
              </p>
            </div>
          </div>

          <div class="flex items-center gap-2 shrink-0">
            <StatusBadge
              v-if="isMerchantDisabled"
              label="请先恢复商家主体"
              tone="info"
              :show-dot="false"
              compact
            />
            <StatusBadge
              v-else-if="hasPendingVenueAppeal(venue.venueId)"
              label="整改申诉审核中"
              tone="warning"
              show-dot
              compact
            />
            <AppButton v-else variant="danger-outline" size="sm" @click="openVenueAppeal(venue)">
              提交整改申诉
            </AppButton>
            <AppButton variant="secondary" size="sm" @click="goToVenue(venue.venueId)">
              查看场馆
            </AppButton>
          </div>
        </div>
      </div>
    </section>

    <!-- Appeals History Filter Bar -->
    <AppFilterBar
      :loading="loading"
      :show-search="false"
      :show-reset="hasActiveFilters"
      @reset="handleResetFilters"
    >
      <div class="w-[188px]">
        <AppSelect
          :model-value="targetTypeFilter"
          :options="APPEAL_TARGET_OPTIONS"
          placeholder="申诉对象类型"
          size="sm"
          clearable
          @update:model-value="(v) => { targetTypeFilter = (v || '') as typeof targetTypeFilter; handleFilterChange(); }"
        />
      </div>

      <div class="w-[164px]">
        <AppSelect
          :model-value="statusFilter"
          :options="APPEAL_STATUS_OPTIONS"
          placeholder="申诉审核状态"
          size="sm"
          clearable
          @update:model-value="(v) => { statusFilter = (v || '') as typeof statusFilter; handleFilterChange(); }"
        />
      </div>
    </AppFilterBar>

    <!-- History Appeals DataTable -->
    <AppDataTable
      :columns="columns"
      :rows="items"
      row-key="appealId"
      :loading="loading"
      :error="errorMessage"
      error-title="加载申诉记录失败"
      :empty-title="hasActiveFilters ? '无符合条件的申诉记录' : '暂无治理申诉记录'"
      :empty-description="
        hasActiveFilters
          ? '清空筛选条件以查看全部历史治理申诉记录。'
          : '商家主体停用或场馆被强制下架后提交的申诉及审核结论会记录在此处。'
      "
      min-table-width="1080px"
      :page="page"
      :page-size="pageSize"
      :total="total"
      :page-size-options="[10, 20, 50]"
      @retry="refreshAll"
      @page-change="handlePageChange"
    >
      <template #cell-target="{ row }">
        <div class="space-y-1">
          <span class="inline-flex h-5 items-center rounded-badge border border-border-subtle bg-surface-subtle px-1.5 text-[11px] font-medium text-ink-secondary">
            {{ APPEAL_TARGET_TYPE_LABEL[(row as GovernanceAppealSummary).targetType] }}
          </span>
          <div
            class="text-[13px] font-semibold text-ink truncate max-w-[200px]"
            :title="(row as GovernanceAppealSummary).targetName || ''"
          >
            {{ (row as GovernanceAppealSummary).targetName || '—' }}
          </div>
        </div>
      </template>

      <template #cell-content="{ row }">
        <div class="space-y-1 max-w-[360px]">
          <div
            v-if="(row as GovernanceAppealSummary).reasonSnapshot"
            class="text-xs text-status-danger-text truncate"
            :title="(row as GovernanceAppealSummary).reasonSnapshot || ''"
          >
            原原因：{{ (row as GovernanceAppealSummary).reasonSnapshot }}
          </div>
          <div class="text-xs text-ink-secondary line-clamp-2 leading-relaxed">
            {{ (row as GovernanceAppealSummary).appealContent }}
          </div>
        </div>
      </template>

      <template #cell-status="{ row }">
        <StatusBadge
          :spec="APPEAL_STATUS_SPEC[(row as GovernanceAppealSummary).appealStatus]"
          compact
        />
      </template>

      <template #cell-review="{ row }">
        <div class="space-y-0.5 max-w-[240px]">
          <div
            class="text-xs line-clamp-2 leading-relaxed"
            :class="
              (row as GovernanceAppealSummary).appealStatus === 'PENDING'
                ? 'text-ink-muted'
                : 'text-ink-secondary'
            "
          >
            {{ resolveAppealConclusionText(row as GovernanceAppealSummary) }}
          </div>
          <div
            v-if="(row as GovernanceAppealSummary).reviewedAt"
            class="text-[11px] text-ink-muted num-tabular"
          >
            {{ formatDateTime((row as GovernanceAppealSummary).reviewedAt) }}
          </div>
        </div>
      </template>

      <template #cell-createdAt="{ row }">
        <span class="text-xs text-ink-secondary num-tabular">
          {{ formatDateTime((row as GovernanceAppealSummary).createdAt) }}
        </span>
      </template>

      <template #cell-actions="{ row }">
        <div class="flex items-center justify-end gap-1.5">
          <AppButton
            size="sm"
            variant="ghost"
            @click="openAppealDetail(row as GovernanceAppealSummary)"
          >
            <template #icon>
              <Eye class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
            </template>
            详情
          </AppButton>
          <AppButton
            v-if="canResubmitRejected(row as GovernanceAppealSummary)"
            size="sm"
            variant="secondary"
            @click="handleResubmitRejected(row as GovernanceAppealSummary)"
          >
            <template #icon>
              <RotateCcw class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
            </template>
            重申
          </AppButton>
        </div>
      </template>
    </AppDataTable>

    <!-- Appeal Detail Right Drawer with Full Reading & AuditTimeline -->
    <AppDrawer
      v-model:open="detailDrawerOpen"
      title="申诉卷宗详情"
      :subtitle="selectedAppeal ? `${APPEAL_TARGET_TYPE_LABEL[selectedAppeal.targetType]} · ${selectedAppeal.targetName || ''}` : ''"
      size="md"
    >
      <div v-if="selectedAppeal" class="space-y-5">
        <div class="flex items-center justify-between gap-3 rounded-card border border-border-subtle bg-surface-subtle p-4">
          <div class="space-y-1 min-w-0">
            <div class="text-xs text-ink-muted">
              {{ APPEAL_TARGET_TYPE_LABEL[selectedAppeal.targetType] }}
            </div>
            <div class="text-base font-semibold text-ink break-words">
              {{ selectedAppeal.targetName || '—' }}
            </div>
          </div>
          <StatusBadge :spec="APPEAL_STATUS_SPEC[selectedAppeal.appealStatus]" />
        </div>

        <div class="space-y-2.5">
          <h4 class="text-xs font-semibold text-ink">申诉处理轨迹</h4>
          <AuditTimeline :items="selectedAppealTimeline" />
        </div>
      </div>

      <template #footer>
        <div v-if="selectedAppeal" class="flex items-center justify-end gap-2.5">
          <AppButton
            v-if="selectedAppeal.venueId"
            variant="secondary"
            @click="goToVenue(selectedAppeal.venueId)"
          >
            查看场馆
          </AppButton>
          <AppButton
            v-if="canResubmitRejected(selectedAppeal)"
            variant="primary"
            @click="handleResubmitRejected(selectedAppeal)"
          >
            重新提交申诉
          </AppButton>
          <AppButton variant="ghost" @click="detailDrawerOpen = false">关闭</AppButton>
        </div>
      </template>
    </AppDrawer>

    <!-- Governance Appeal Submission Modal -->
    <GovernanceAppealModalV2
      v-model:open="appealModalOpen"
      :target-type="modalTargetType"
      :target-name="modalTargetName"
      :venue-id="modalVenueId"
      :governance-reason="modalGovernanceReason"
      :default-contact-name="merchantStore.profile?.contactName"
      :default-contact-phone="merchantStore.profile?.contactPhone"
      @submitted="handleAppealSubmitted"
    />
  </div>
</template>

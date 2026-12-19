<script setup lang="ts">
import { computed } from 'vue';
import { useRouter } from 'vue-router';
import {
  Building2,
  Copy,
  ExternalLink,
  FileWarning,
  Phone,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
  User,
} from 'lucide-vue-next';
import {
  AppButton,
  AppConfirmModal,
  AppEmptyState,
  AppErrorState,
  AppInlineAlert,
  AppPageHeader,
  AppPagination,
  AppSkeleton,
  AppTextarea,
  StatusBadge,
} from '@/components/ui';
import { AuditTimeline, type AuditTimelineItem } from '@/components/v2';
import { useAdminAppeals } from '@/composables/useAdminAppeals';
import { APPEAL_STATUS_SPEC, APPEAL_TARGET_TYPE_LABEL } from '@/domain/statusRegistry';
import type { AppealStatus, AppealTargetType, GovernanceAppealSummary } from '@/types/appeal';
import { formatDateTime } from '@/utils/formatters';

const router = useRouter();

const {
  loading,
  loadError,
  items,
  page,
  pageSize,
  total,
  targetTypeFilter,
  statusFilter,
  selectedAppeal,
  reviewReason,
  reviewReasonError,
  reviewSubmitError,
  isConflictError,
  reviewSubmitting,
  confirmOpen,
  pendingDecision,
  switchGuardOpen,
  fetchAppeals,
  setTargetTypeFilter,
  setStatusFilter,
  handlePageChange,
  requestSelectAppeal,
  confirmDiscardAndSwitch,
  moveSelection,
  requestSubmitDecision,
  confirmSubmitDecision,
  copyContactPhone,
} = useAdminAppeals();

const targetTypePills: Array<{ label: string; value: AppealTargetType | '' }> = [
  { label: '全部对象', value: '' },
  { label: '商家主体', value: 'MERCHANT' },
  { label: '场馆整改', value: 'VENUE' },
];

const statusPills: Array<{ label: string; value: AppealStatus | '' }> = [
  { label: '待审核', value: 'PENDING' },
  { label: '已通过', value: 'APPROVED' },
  { label: '已驳回', value: 'REJECTED' },
  { label: '已自动关闭', value: 'CLOSED' },
  { label: '全部状态', value: '' },
];

function buildTimeline(appeal: GovernanceAppealSummary): AuditTimelineItem[] {
  const result: AuditTimelineItem[] = [
    {
      id: `submit-${appeal.appealId}`,
      title: `商家提交${APPEAL_TARGET_TYPE_LABEL[appeal.targetType]}申诉`,
      timestamp: formatDateTime(appeal.createdAt),
      actor: appeal.merchantName || appeal.targetName || '商家成员',
      tone: 'info',
      statusLabel: '已提交',
      description: appeal.appealContent,
    },
  ];

  if (appeal.appealStatus === 'PENDING') {
    result.push({
      id: `pending-${appeal.appealId}`,
      title: '等待平台管理员仲裁',
      timestamp: '待处理',
      tone: 'warning',
      statusLabel: '待审核',
      description:
        appeal.targetType === 'MERCHANT'
          ? '审核通过后将同事务恢复商家为「正常合作」并解除工作台只读限制。'
          : '审核通过后将同事务解除场馆强制下架并恢复为「未上架」状态。',
    });
  } else if (appeal.appealStatus === 'APPROVED') {
    result.push({
      id: `approved-${appeal.appealId}`,
      title: '申诉审核通过 · 目标已自动恢复',
      timestamp: formatDateTime(appeal.reviewedAt),
      tone: 'success',
      statusLabel: '已通过',
      description: appeal.reviewReason || '审核通过，已同步恢复目标状态。',
    });
  } else if (appeal.appealStatus === 'REJECTED') {
    result.push({
      id: `rejected-${appeal.appealId}`,
      title: '申诉已驳回 · 原治理状态维持不变',
      timestamp: formatDateTime(appeal.reviewedAt),
      tone: 'danger',
      statusLabel: '已驳回',
      description: appeal.reviewReason || '未通过整改核验。',
    });
  } else {
    // D-03 fix: CLOSED appeal displays explicit auto-close reason when reviewReason is null
    result.push({
      id: `closed-${appeal.appealId}`,
      title: '申诉已由系统自动关闭',
      timestamp: formatDateTime(appeal.reviewedAt),
      tone: 'neutral',
      statusLabel: '已自动关闭',
      description:
        appeal.reviewReason || '平台已直接恢复目标状态，系统自动关闭该待审申诉。',
    });
  }

  return result;
}

const activeTimeline = computed<AuditTimelineItem[]>(() =>
  selectedAppeal.value ? buildTimeline(selectedAppeal.value) : [],
);

const confirmModalTitle = computed(() =>
  pendingDecision.value === 'APPROVE'
    ? '确认通过申诉并自动恢复目标'
    : '确认驳回该治理申诉',
);

const confirmImpactWarning = computed(() => {
  if (!selectedAppeal.value) return '';
  if (pendingDecision.value === 'APPROVE') {
    return selectedAppeal.value.targetType === 'MERCHANT'
      ? '通过后将同事务自动把该商家主体恢复为「正常合作」状态，并立即解除商家工作台只读限制。'
      : '通过后将同事务自动解除该场馆的强制下架并恢复为「未上架」状态，商家核对后可自行开启营业。';
  }
  return '驳回不会解除当前停用或强制下架状态，且会完整保留原治理原因；商家整改后可重新发起申诉。';
});

function handleQueueKeydown(event: KeyboardEvent): void {
  if (event.key === 'ArrowDown') {
    event.preventDefault();
    moveSelection(1);
  } else if (event.key === 'ArrowUp') {
    event.preventDefault();
    moveSelection(-1);
  }
}
</script>

<template>
  <div class="space-y-4">
    <AppPageHeader
      title="治理申诉仲裁台"
      subtitle="左右分栏对照核查平台原治理原因与商家整改陈述；审批通过将同事务自动恢复受限目标"
    >
      <template #badge>
        <StatusBadge
          :label="`共 ${total} 条记录`"
          tone="neutral"
          :show-dot="false"
          compact
        />
      </template>
      <template #actions>
        <AppButton variant="secondary" size="sm" :loading="loading" @click="fetchAppeals">
          <template #icon>
            <RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
          </template>
          刷新队列
        </AppButton>
      </template>
    </AppPageHeader>

    <!-- Compact Dual Filter Strip -->
    <section
      class="flex flex-wrap items-center justify-between gap-4 rounded-card border border-border-subtle bg-surface px-4 py-3"
    >
      <div class="flex flex-wrap items-center gap-4">
        <div class="flex items-center gap-1.5">
          <span class="text-xs text-ink-muted mr-1">申诉对象：</span>
          <button
            v-for="pill in targetTypePills"
            :key="pill.value || 'ALL_TYPE'"
            type="button"
            :class="[
              'h-7 rounded-control px-2.5 text-xs font-medium transition-colors',
              targetTypeFilter === pill.value
                ? 'bg-brand text-white font-semibold'
                : 'bg-surface-subtle text-ink-secondary hover:bg-surface-hover hover:text-ink',
            ]"
            @click="setTargetTypeFilter(pill.value)"
          >
            {{ pill.label }}
          </button>
        </div>

        <div class="h-4 w-px bg-border-subtle" aria-hidden="true" />

        <div class="flex items-center gap-1.5">
          <span class="text-xs text-ink-muted mr-1">审理状态：</span>
          <button
            v-for="pill in statusPills"
            :key="pill.value || 'ALL_STATUS'"
            type="button"
            :class="[
              'h-7 rounded-control px-2.5 text-xs font-medium transition-colors',
              statusFilter === pill.value
                ? 'bg-brand-soft text-brand font-semibold border border-brand-border'
                : 'text-ink-secondary hover:bg-surface-hover hover:text-ink',
            ]"
            @click="setStatusFilter(pill.value)"
          >
            {{ pill.label }}
          </button>
        </div>
      </div>

      <span class="text-[11px] text-ink-muted">
        支持方向键 ↑/↓ 快速切换左侧队列
      </span>
    </section>

    <!-- Split Audit Workbench: Left Queue (400px) + Right Full Dossier -->
    <div class="grid grid-cols-[400px_minmax(0,1fr)] gap-4 items-start">
      <!-- Left Queue Panel -->
      <aside
        class="rounded-card border border-border-subtle bg-surface overflow-hidden"
        @keydown="handleQueueKeydown"
      >
        <div class="flex items-center justify-between border-b border-border-subtle bg-surface-subtle px-4 py-2.5">
          <span class="text-xs font-semibold text-ink">申诉队列</span>
          <span class="text-[11px] text-ink-muted num-tabular">
            本页 {{ items.length }} / 共 {{ total }} 条
          </span>
        </div>

        <div v-if="loadError" class="p-4">
          <AppErrorState
            title="加载申诉队列失败"
            :description="loadError"
            @retry="fetchAppeals"
          />
        </div>

        <div v-else-if="loading && items.length === 0" class="divide-y divide-border-subtle">
          <div v-for="idx in 5" :key="idx" class="p-4 space-y-2">
            <div class="flex justify-between">
              <AppSkeleton width="150px" height="16px" />
              <AppSkeleton width="56px" height="18px" />
            </div>
            <AppSkeleton width="100%" height="14px" />
            <AppSkeleton width="65%" height="12px" />
          </div>
        </div>

        <div v-else-if="items.length === 0" class="p-4">
          <AppEmptyState
            :title="statusFilter === 'PENDING' ? '当前无待审核治理申诉' : '暂无符合条件的申诉记录'"
            :description="
              statusFilter === 'PENDING'
                ? '所有待审治理申诉均已处理完毕，可切换查看历史归档卷宗。'
                : '可放宽申诉对象或状态筛选条件重新检索。'
            "
            compact
          >
            <template #icon>
              <FileWarning class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
            </template>
            <template #actions>
              <AppButton
                v-if="statusFilter !== '' || targetTypeFilter !== ''"
                variant="secondary"
                size="sm"
                @click="targetTypeFilter = ''; setStatusFilter('')"
              >
                查看全部历史申诉
              </AppButton>
            </template>
          </AppEmptyState>
        </div>

        <template v-else>
          <div class="max-h-[620px] overflow-y-auto divide-y divide-border-subtle">
            <button
              v-for="item in items"
              :key="item.appealId"
              type="button"
              :aria-current="selectedAppeal?.appealId === item.appealId ? 'true' : undefined"
              :class="[
                'relative w-full px-4 py-3.5 text-left transition-colors',
                selectedAppeal?.appealId === item.appealId
                  ? 'bg-brand-soft/65'
                  : 'bg-surface hover:bg-surface-hover',
              ]"
              @click="requestSelectAppeal(item.appealId)"
            >
              <span
                v-if="selectedAppeal?.appealId === item.appealId"
                class="absolute left-0 top-0 bottom-0 w-[3px] bg-brand"
                aria-hidden="true"
              />

              <div class="flex items-start justify-between gap-2">
                <div class="flex items-center gap-1.5 min-w-0">
                  <span
                    class="shrink-0 rounded-badge border border-border-default bg-surface px-1.5 py-0.5 text-[10px] font-semibold text-ink-secondary"
                  >
                    {{ APPEAL_TARGET_TYPE_LABEL[item.targetType] }}
                  </span>
                  <span class="text-[13px] font-semibold text-ink truncate">
                    {{ item.targetName || '未命名对象' }}
                  </span>
                </div>
                <StatusBadge
                  :spec="APPEAL_STATUS_SPEC[item.appealStatus]"
                  compact
                />
              </div>

              <p class="mt-1.5 text-xs text-ink-secondary line-clamp-2 leading-relaxed">
                {{ item.appealContent }}
              </p>

              <div class="mt-2 flex items-center justify-between gap-2 text-[11px] text-ink-muted">
                <span class="truncate">
                  {{ item.targetType === 'VENUE' ? `商家：${item.merchantName || '—'}` : `单号 ${item.appealId}` }}
                </span>
                <span class="shrink-0 num-tabular">{{ formatDateTime(item.createdAt) }}</span>
              </div>
            </button>
          </div>

          <div v-if="total > pageSize" class="border-t border-border-subtle px-2 py-1">
            <AppPagination
              :page="page"
              :page-size="pageSize"
              :total="total"
              :page-size-options="[10, 20, 50]"
              :show-total="false"
              @change="handlePageChange"
            />
          </div>
        </template>
      </aside>

      <!-- Right Full Governance Audit Dossier -->
      <section class="rounded-card border border-border-subtle bg-surface overflow-hidden min-w-0">
        <div v-if="!selectedAppeal" class="p-8">
          <AppEmptyState
            title="请选择左侧申诉记录查看完整卷宗"
            description="选中任意申诉后，此处将对照展示平台原治理原因快照、商家整改陈述、联系人信息、审理轨迹与原地仲裁表单。"
          >
            <template #icon>
              <ShieldCheck class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
            </template>
          </AppEmptyState>
        </div>

        <div v-else class="divide-y divide-border-subtle">
          <!-- Dossier Header -->
          <div class="flex items-start justify-between gap-4 px-6 py-4 bg-surface-subtle">
            <div class="min-w-0 space-y-1.5">
              <div class="flex flex-wrap items-center gap-2">
                <span
                  class="rounded-badge border border-border-strong bg-surface px-2 py-0.5 text-[11px] font-semibold text-ink"
                >
                  {{ APPEAL_TARGET_TYPE_LABEL[selectedAppeal.targetType] }}
                </span>
                <h2 class="text-base font-semibold text-ink truncate">
                  {{ selectedAppeal.targetName || '未命名申诉对象' }}
                </h2>
                <StatusBadge :spec="APPEAL_STATUS_SPEC[selectedAppeal.appealStatus]" compact />
              </div>

              <div class="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-ink-muted">
                <span class="inline-flex items-center gap-1">
                  <Building2 class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
                  <span>所属商家：{{ selectedAppeal.merchantName || '—' }}</span>
                </span>
                <span class="font-mono-code">申诉 ID: {{ selectedAppeal.appealId }}</span>
                <span class="num-tabular">提交于 {{ formatDateTime(selectedAppeal.createdAt) }}</span>
              </div>
            </div>

            <AppButton
              v-if="selectedAppeal.venueId"
              variant="secondary"
              size="sm"
              @click="router.push(`/admin/venues/${selectedAppeal.venueId}`)"
            >
              <template #icon>
                <ExternalLink class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
              </template>
              核查场馆详情
            </AppButton>
          </div>

          <!-- Dual Comparison Blocks: Original Governance Reason vs Merchant Appeal -->
          <div class="grid grid-cols-2 gap-4 p-6">
            <!-- Block 1: Original Governance Fact -->
            <div
              class="rounded-card border border-status-danger-border bg-status-danger-bg/60 p-4 space-y-2"
            >
              <div class="flex items-center gap-1.5 text-xs font-semibold text-status-danger-text">
                <ShieldAlert class="h-4 w-4 shrink-0" :stroke-width="1.75" aria-hidden="true" />
                <span>
                  原平台治理原因快照（{{
                    selectedAppeal.targetType === 'MERCHANT' ? '商家主体停用' : '场馆强制下架'
                  }}）
                </span>
              </div>
              <p class="text-[13px] text-ink leading-relaxed break-words">
                {{ selectedAppeal.reasonSnapshot || '系统未记录原治理文字原因' }}
              </p>
            </div>

            <!-- Block 2: Merchant Rectification Statement + Contact -->
            <div class="rounded-card border border-border-default bg-surface p-4 space-y-3">
              <div class="text-xs font-semibold text-ink">商家整改与申诉陈述</div>
              <p class="text-[13px] text-ink-secondary leading-relaxed break-words">
                {{ selectedAppeal.appealContent }}
              </p>

              <div
                v-if="selectedAppeal.contactName || selectedAppeal.contactPhone"
                class="flex flex-wrap items-center justify-between gap-2 border-t border-border-subtle pt-2.5 text-xs text-ink-secondary"
              >
                <div class="flex items-center gap-3">
                  <span v-if="selectedAppeal.contactName" class="inline-flex items-center gap-1">
                    <User class="h-3.5 w-3.5 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
                    <span>{{ selectedAppeal.contactName }}</span>
                  </span>
                  <span
                    v-if="selectedAppeal.contactPhone"
                    class="inline-flex items-center gap-1 font-medium text-ink num-tabular"
                  >
                    <Phone class="h-3.5 w-3.5 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
                    <span>{{ selectedAppeal.contactPhone }}</span>
                  </span>
                </div>
                <button
                  v-if="selectedAppeal.contactPhone"
                  type="button"
                  class="inline-flex items-center gap-1 text-[11px] font-medium text-brand hover:underline"
                  @click="copyContactPhone(selectedAppeal.contactPhone)"
                >
                  <Copy class="h-3 w-3" :stroke-width="1.5" aria-hidden="true" />
                  <span>复制电话</span>
                </button>
              </div>
            </div>
          </div>

          <!-- Arbitration Decision Zone (Only for PENDING appeals) -->
          <div v-if="selectedAppeal.appealStatus === 'PENDING'" class="p-6 space-y-4 bg-surface-subtle/50">
            <div class="flex items-center justify-between">
              <h3 class="text-sm font-semibold text-ink">原地仲裁结论</h3>
              <span class="text-xs text-ink-muted">所有审批结论均记入平台审核轨迹</span>
            </div>

            <AppInlineAlert
              tone="info"
              compact
              :description="
                selectedAppeal.targetType === 'MERCHANT'
                  ? '联动规则：点击「通过并恢复商家」将同事务把该商家主体恢复为「正常合作」；驳回则维持停用状态。'
                  : '联动规则：点击「通过并解除强下架」将同事务把该场馆恢复为「未上架」（由商家确认后手动上架）；驳回则维持强下架。'
              "
            />

            <AppInlineAlert
              v-if="reviewSubmitError"
              tone="danger"
              compact
              :description="reviewSubmitError"
            >
              <template v-if="isConflictError" #actions>
                <AppButton variant="secondary" size="sm" @click="fetchAppeals">
                  刷新队列
                </AppButton>
              </template>
            </AppInlineAlert>

            <AppTextarea
              id="admin-appeal-reason"
              v-model="reviewReason"
              label="审核结论说明（必填）"
              placeholder="请对照原治理原因与商家整改说明，填写具体的审核通过或驳回依据"
              :rows="3"
              :maxlength="512"
              show-count
              required
              :error="reviewReasonError"
              @update:model-value="reviewReasonError = ''"
            />

            <div class="flex items-center justify-end gap-2.5">
              <AppButton
                variant="danger-outline"
                size="md"
                :disabled="reviewSubmitting"
                @click="requestSubmitDecision('REJECT')"
              >
                驳回申诉
              </AppButton>
              <AppButton
                variant="primary"
                size="md"
                :loading="reviewSubmitting"
                @click="requestSubmitDecision('APPROVE')"
              >
                {{
                  selectedAppeal.targetType === 'MERCHANT'
                    ? '通过并恢复商家'
                    : '通过并解除强下架'
                }}
              </AppButton>
            </div>
          </div>

          <!-- Lifecycle Audit Timeline -->
          <div class="p-6 space-y-3">
            <h3 class="text-xs font-semibold text-ink-secondary">申诉审理轨迹</h3>
            <AuditTimeline :items="activeTimeline" />
          </div>
        </div>
      </section>
    </div>

    <!-- Arbitration Final Confirmation Modal -->
    <AppConfirmModal
      v-model:open="confirmOpen"
      :title="confirmModalTitle"
      :subtitle="
        selectedAppeal
          ? `${APPEAL_TARGET_TYPE_LABEL[selectedAppeal.targetType]} · ${selectedAppeal.targetName}`
          : ''
      "
      :description="`审核结论：${reviewReason.trim()}`"
      :impact-warning="confirmImpactWarning"
      :tone="pendingDecision === 'REJECT' ? 'danger' : 'primary'"
      :confirm-text="pendingDecision === 'APPROVE' ? '确认通过并恢复' : '确认驳回'"
      :busy="reviewSubmitting"
      @confirm="confirmSubmitDecision"
    />

    <!-- Unsaved Review Reason Switch Guard -->
    <AppConfirmModal
      v-model:open="switchGuardOpen"
      title="当前审核结论尚未提交"
      description="您已为当前申诉填写了审核结论草稿。切换至其他申诉将清空当前草稿内容，是否继续？"
      tone="warning"
      confirm-text="清空草稿并切换"
      cancel-text="留在此申诉"
      @confirm="confirmDiscardAndSwitch"
    />
  </div>
</template>

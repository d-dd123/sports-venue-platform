<script setup lang="ts">
import { computed, onMounted } from 'vue';
import { useRouter } from 'vue-router';
import {
  Building2,
  ExternalLink,
  FileWarning,
  RefreshCw,
  Users,
} from 'lucide-vue-next';
import {
  AppButton,
  AppDataTable,
  AppDrawer,
  AppEmptyState,
  AppInlineAlert,
  AppMetricStrip,
  AppModal,
  AppPageHeader,
  AppSelect,
  AppSkeleton,
  AppTabs,
  AppTextarea,
  StatusBadge,
  type DataTableColumn,
  type MetricStripItem,
  type SelectOption,
  type TabItem,
} from '@/components/ui';
import { AuditTimeline, type AuditTimelineItem } from '@/components/v2';
import { useAdminDashboard, type AdminHomeTab } from '@/composables/useAdminDashboard';
import {
  MERCHANT_STATUS_SPEC,
  VENUE_REVIEW_STATUS_SPEC,
  VENUE_STATUS_SPEC,
} from '@/domain/statusRegistry';
import type { MerchantStatus } from '@/types/merchant';
import { SPORT_TYPE_LABEL_MAP, type VenueSummary } from '@/types/venue';

const router = useRouter();

const {
  loadingMetrics,
  pendingMerchantCount,
  pendingVenueCount,
  pendingAppealCount,
  platformOrderCount,
  activeTab,
  pageSize,
  pendingMerchantsLoading,
  pendingMerchantsError,
  pendingMerchants,
  pendingMerchantsPage,
  pendingMerchantsTotal,
  pendingVenuesLoading,
  pendingVenuesError,
  pendingVenues,
  pendingVenuesPage,
  pendingVenuesTotal,
  merchantsLoading,
  merchantsError,
  merchants,
  merchantsPage,
  merchantsTotal,
  merchantStatusFilter,
  pendingVenueByMerchant,
  dossierOpen,
  dossierMerchant,
  dossierVenuesLoading,
  dossierVenuesError,
  dossierVenues,
  actionModalOpen,
  actionMeta,
  actionReason,
  actionReasonError,
  actionSubmitError,
  actionSubmitting,
  switchTab,
  fetchPendingMerchants,
  fetchPendingVenues,
  fetchMerchants,
  fetchDossierVenues,
  openMerchantDossier,
  openGovernanceAction,
  submitGovernanceAction,
  refreshAll,
  initFromRoute,
} = useAdminDashboard();

const metricItems = computed<MetricStripItem[]>(() => [
  {
    key: 'pending-merchants',
    label: '待审商家入驻',
    value: pendingMerchantCount.value,
    hint: pendingMerchantCount.value > 0 ? '点击立即处理' : '已清零',
    tone: pendingMerchantCount.value > 0 ? 'warning' : 'default',
    clickable: true,
  },
  {
    key: 'pending-venues',
    label: '待审场馆资料',
    value: pendingVenueCount.value,
    hint: pendingVenueCount.value > 0 ? '全局待审队列' : '已清零',
    tone: pendingVenueCount.value > 0 ? 'warning' : 'default',
    clickable: true,
  },
  {
    key: 'pending-appeals',
    label: '待审治理申诉',
    value: pendingAppealCount.value,
    hint: pendingAppealCount.value > 0 ? '前往申诉仲裁' : '无待审',
    tone: pendingAppealCount.value > 0 ? 'danger' : 'default',
    clickable: true,
  },
  {
    key: 'platform-orders',
    label: '全平台订单总量',
    value: platformOrderCount.value,
    hint: '只读检索监控',
    tone: 'default',
    clickable: true,
  },
]);

const taskTabs = computed<TabItem<AdminHomeTab>[]>(() => [
  { key: 'pending-merchants', label: '待审入驻队列', count: pendingMerchantCount.value, countTone: 'warning' },
  { key: 'pending-venues', label: '待审场馆队列', count: pendingVenueCount.value, countTone: 'warning' },
  { key: 'merchants', label: '全部商家名录' },
]);

const merchantStatusOptions: SelectOption<MerchantStatus | ''>[] = [
  { label: '全部状态', value: '' },
  { label: '入驻待审核', value: 'PENDING' },
  { label: '正常合作', value: 'ACTIVE' },
  { label: '入驻已驳回', value: 'REJECTED' },
  { label: '已停用', value: 'DISABLED' },
];

const pendingMerchantColumns: DataTableColumn[] = [
  { key: 'merchant', label: '经营主体与申请 ID', minWidth: '240px' },
  { key: 'contact', label: '联系人与手机', width: '156px', nowrap: true },
  { key: 'status', label: '当前状态', width: '124px', nowrap: true },
  { key: 'updatedAt', label: '提交 / 更新时间', width: '156px', numeric: true, nowrap: true },
  { key: 'actions', label: '审核操作', align: 'right', width: '210px', nowrap: true },
];

const pendingVenueColumns: DataTableColumn[] = [
  { key: 'venue', label: '场馆名称与地址', minWidth: '240px' },
  { key: 'sports', label: '运动项目', minWidth: '120px' },
  { key: 'status', label: '审核 / 运营态', width: '156px', nowrap: true },
  { key: 'merchant', label: '归属商家与电话', width: '168px', nowrap: true },
  { key: 'actions', label: '核查与审核', align: 'right', width: '220px', nowrap: true },
];

const merchantDirectoryColumns: DataTableColumn[] = [
  { key: 'merchant', label: '经营主体', minWidth: '220px' },
  { key: 'contact', label: '联系人与手机', width: '156px', nowrap: true },
  { key: 'status', label: '主体状态与待审提示', width: '176px', nowrap: true },
  { key: 'reason', label: '最近治理 / 审核说明', minWidth: '200px' },
  { key: 'actions', label: '治理操作', align: 'right', width: '210px', nowrap: true },
];

const dossierTimelineItems = computed<AuditTimelineItem[]>(() => {
  const m = dossierMerchant.value;
  if (!m) return [];
  const items: AuditTimelineItem[] = [];
  if (m.updatedAt) {
    const spec = MERCHANT_STATUS_SPEC[m.merchantStatus];
    items.push({
      id: `status-${m.merchantId}`,
      title: '当前主体状态与治理说明',
      statusLabel: spec.label,
      tone: spec.tone,
      timestamp: formatDateTime(m.updatedAt),
      description: m.reviewReason || '无附加治理或审核说明',
    });
  }
  if (m.createdAt) {
    items.push({
      id: `created-${m.merchantId}`,
      title: '商家入驻申请提交',
      tone: 'info',
      timestamp: formatDateTime(m.createdAt),
      meta: [
        { label: '申请人 ID', value: m.applicantUserId, mono: true },
        { label: '联系电话', value: m.contactPhone },
      ],
    });
  }
  return items;
});

function handleMetricSelect(key: string): void {
  if (key === 'pending-merchants') {
    void switchTab('pending-merchants');
  } else if (key === 'pending-venues') {
    void switchTab('pending-venues');
  } else if (key === 'pending-appeals') {
    void router.push('/admin/appeals');
  } else if (key === 'platform-orders') {
    void router.push('/admin/orders');
  }
}

function handleStatusFilterChange(value: string | number): void {
  merchantStatusFilter.value = String(value) as MerchantStatus | '';
  merchantsPage.value = 1;
  void fetchMerchants();
}

function formatLocation(venue: VenueSummary): string {
  const parts = [venue.province, venue.city, venue.district].filter((p): p is string => Boolean(p && p.trim()));
  return [...new Set(parts)].join(' · ');
}

function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return '—';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return d.toLocaleString('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  });
}

function goToAdminVenueDetail(venue: VenueSummary): void {
  void router.push({
    name: 'admin-venue-detail',
    params: { venueId: venue.venueId },
    query: { merchantId: venue.merchantId },
  });
}

onMounted(() => {
  void initFromRoute();
});
</script>

<template>
  <div class="space-y-4">
    <!-- Top Header -->
    <AppPageHeader
      title="审核与运营治理"
      subtitle="集中处理商家入驻审核、全平台待审场馆核查与商家主体风控状态治理"
    >
      <template #actions>
        <AppButton size="md" variant="secondary" @click="router.push('/admin/appeals')">
          <template #icon><FileWarning class="h-3.5 w-3.5" :stroke-width="1.5" /></template>
          申诉仲裁
          <span
            v-if="pendingAppealCount > 0"
            class="ml-0.5 rounded bg-status-danger-bg px-1.5 py-0.5 text-[11px] font-semibold text-status-danger-text num-tabular"
          >
            {{ pendingAppealCount }}
          </span>
        </AppButton>
        <AppButton size="md" variant="secondary" @click="router.push('/admin/users')">
          <template #icon><Users class="h-3.5 w-3.5" :stroke-width="1.5" /></template>
          用户管理
        </AppButton>
        <AppButton
          size="md"
          variant="primary"
          :loading="loadingMetrics || pendingMerchantsLoading || pendingVenuesLoading || merchantsLoading"
          @click="refreshAll"
        >
          <template #icon><RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" /></template>
          刷新队列
        </AppButton>
      </template>
    </AppPageHeader>

    <!-- Real Governance Metric Strip (Zero decorative charts, 100% real counts) -->
    <AppMetricStrip
      :items="metricItems"
      :loading="loadingMetrics"
      @select="handleMetricSelect"
    />

    <!-- Task-Driven Audit Workbench (Zero table-inside-table!) -->
    <section class="rounded-card border border-border-subtle bg-surface overflow-hidden">
      <!-- Tab Header & Contextual Filters -->
      <div class="flex items-center justify-between gap-3 border-b border-border-subtle px-4 py-2.5">
        <AppTabs
          :model-value="activeTab"
          :items="taskTabs"
          variant="solid"
          aria-label="治理任务队列"
          @change="(key) => switchTab(key as AdminHomeTab)"
        />

        <div v-if="activeTab === 'merchants'" class="flex items-center gap-2">
          <span class="text-xs text-ink-muted shrink-0">主体状态</span>
          <div class="w-[144px]">
            <AppSelect
              id="admin-merchant-status"
              :model-value="merchantStatusFilter"
              :options="merchantStatusOptions"
              size="sm"
              @change="handleStatusFilterChange"
            />
          </div>
        </div>
      </div>

      <!-- TAB 1: Pending Merchant Applications Queue -->
      <AppDataTable
        v-if="activeTab === 'pending-merchants'"
        :columns="pendingMerchantColumns"
        :rows="pendingMerchants"
        row-key="merchantId"
        :loading="pendingMerchantsLoading"
        :skeleton-rows="4"
        :error="pendingMerchantsError"
        error-title="加载待审入驻队列失败"
        :page="pendingMerchantsPage"
        :page-size="pageSize"
        :total="pendingMerchantsTotal"
        min-table-width="780px"
        @retry="fetchPendingMerchants"
        @page-change="({ page: p }) => { pendingMerchantsPage = p; fetchPendingMerchants(); }"
      >
        <template #empty>
          <AppEmptyState
            title="当前无待审核的商家入驻申请"
            description="所有入驻申请均已处理完成，可切换至「待审场馆队列」或「全部商家名录」。"
          >
            <template #actions>
              <AppButton size="sm" variant="secondary" @click="switchTab('merchants')">
                查看全部商家名录
              </AppButton>
            </template>
          </AppEmptyState>
        </template>

        <template #cell-merchant="{ row }">
          <button
            type="button"
            class="font-semibold text-ink hover:underline text-left line-clamp-1"
            @click="openMerchantDossier(row)"
          >
            {{ row.businessName }}
          </button>
          <div class="mt-0.5 text-[11px] text-ink-muted font-mono-code whitespace-nowrap">
            ID {{ row.merchantId }} · 申请人 {{ row.applicantUserId }}
          </div>
        </template>

        <template #cell-contact="{ row }">
          <div class="font-medium text-ink">{{ row.contactName }}</div>
          <div class="text-xs text-ink-secondary num-tabular">{{ row.contactPhone }}</div>
        </template>

        <template #cell-status="{ row }">
          <StatusBadge :spec="MERCHANT_STATUS_SPEC[row.merchantStatus]" />
        </template>

        <template #cell-updatedAt="{ row }">
          <span class="text-xs text-ink-secondary">{{ formatDateTime(row.updatedAt || row.createdAt) }}</span>
        </template>

        <template #cell-actions="{ row }">
          <div class="inline-flex items-center justify-end gap-1.5">
            <AppButton
              size="sm"
              variant="primary"
              @click="openGovernanceAction({ kind: 'APPROVE_MERCHANT', target: row })"
            >
              通过入驻
            </AppButton>
            <AppButton
              size="sm"
              variant="danger-outline"
              @click="openGovernanceAction({ kind: 'REJECT_MERCHANT', target: row })"
            >
              驳回
            </AppButton>
            <AppButton size="sm" variant="ghost" @click="openMerchantDossier(row)">
              卷宗
            </AppButton>
          </div>
        </template>
      </AppDataTable>

      <!-- TAB 2: Global Pending Venues Queue -->
      <AppDataTable
        v-else-if="activeTab === 'pending-venues'"
        :columns="pendingVenueColumns"
        :rows="pendingVenues"
        row-key="venueId"
        :loading="pendingVenuesLoading"
        :skeleton-rows="4"
        :error="pendingVenuesError"
        error-title="加载待审场馆队列失败"
        :page="pendingVenuesPage"
        :page-size="pageSize"
        :total="pendingVenuesTotal"
        min-table-width="820px"
        @retry="fetchPendingVenues"
        @page-change="({ page: p }) => { pendingVenuesPage = p; fetchPendingVenues(); }"
      >
        <template #empty>
          <AppEmptyState
            title="当前无待审核场馆"
            description="全平台待审场馆已处理完毕，可前往「全部商家名录」按商家巡查场馆配置。"
          >
            <template #actions>
              <AppButton size="sm" variant="secondary" @click="switchTab('merchants')">
                查看全部商家名录
              </AppButton>
            </template>
          </AppEmptyState>
        </template>

        <template #cell-venue="{ row }">
          <button
            type="button"
            class="font-semibold text-ink hover:underline text-left line-clamp-1"
            @click="goToAdminVenueDetail(row)"
          >
            {{ row.venueName }}
          </button>
          <div class="mt-0.5 text-xs text-ink-muted line-clamp-1">
            {{ formatLocation(row) }} · {{ row.address }}
          </div>
        </template>

        <template #cell-sports="{ row }">
          <div class="flex flex-wrap gap-1">
            <span
              v-for="sport in row.sportTypes"
              :key="sport"
              class="inline-flex h-5 items-center whitespace-nowrap rounded-badge border border-border-subtle bg-surface-subtle px-1.5 text-[11px] text-ink-secondary"
            >
              {{ SPORT_TYPE_LABEL_MAP[sport] ?? sport }}
            </span>
          </div>
        </template>

        <template #cell-status="{ row }">
          <div class="flex flex-wrap items-center gap-1.5">
            <StatusBadge compact :spec="VENUE_REVIEW_STATUS_SPEC[row.reviewStatus]" />
            <StatusBadge compact :spec="VENUE_STATUS_SPEC[row.venueStatus]" />
          </div>
        </template>

        <template #cell-merchant="{ row }">
          <div class="text-xs font-mono-code text-ink-secondary">商家 {{ row.merchantId }}</div>
          <div class="text-xs text-ink-muted num-tabular">{{ row.contactPhone }}</div>
        </template>

        <template #cell-actions="{ row }">
          <div class="inline-flex items-center justify-end gap-1.5">
            <AppButton
              size="sm"
              variant="primary"
              @click="openGovernanceAction({ kind: 'APPROVE_VENUE', target: row })"
            >
              通过审核
            </AppButton>
            <AppButton
              size="sm"
              variant="danger-outline"
              @click="openGovernanceAction({ kind: 'REJECT_VENUE', target: row })"
            >
              驳回
            </AppButton>
            <AppButton size="sm" variant="secondary" @click="goToAdminVenueDetail(row)">
              核查详情
            </AppButton>
          </div>
        </template>
      </AppDataTable>

      <!-- TAB 3: All Merchants Directory (Flat Table + Right-Side Dossier Drawer) -->
      <AppDataTable
        v-else
        :columns="merchantDirectoryColumns"
        :rows="merchants"
        row-key="merchantId"
        :loading="merchantsLoading"
        :skeleton-rows="5"
        :error="merchantsError"
        error-title="加载商家名录失败"
        :page="merchantsPage"
        :page-size="pageSize"
        :total="merchantsTotal"
        min-table-width="820px"
        @retry="fetchMerchants"
        @page-change="({ page: p }) => { merchantsPage = p; fetchMerchants(); }"
      >
        <template #empty>
          <AppEmptyState
            title="暂无符合条件的商家记录"
            description="可切换状态筛选查看其他状态的商家主体。"
          >
            <template v-if="merchantStatusFilter" #actions>
              <AppButton
                size="sm"
                variant="secondary"
                @click="merchantStatusFilter = ''; merchantsPage = 1; fetchMerchants()"
              >
                重置筛选
              </AppButton>
            </template>
          </AppEmptyState>
        </template>

        <template #cell-merchant="{ row }">
          <button
            type="button"
            class="font-semibold text-ink hover:underline text-left line-clamp-1"
            @click="openMerchantDossier(row)"
          >
            {{ row.businessName }}
          </button>
          <div class="mt-0.5 text-[11px] text-ink-muted font-mono-code whitespace-nowrap">
            ID {{ row.merchantId }}
          </div>
        </template>

        <template #cell-contact="{ row }">
          <div class="text-ink">{{ row.contactName }}</div>
          <div class="text-xs text-ink-secondary num-tabular">{{ row.contactPhone }}</div>
        </template>

        <template #cell-status="{ row }">
          <div class="flex flex-wrap items-center gap-1.5">
            <StatusBadge :spec="MERCHANT_STATUS_SPEC[row.merchantStatus]" />
            <span
              v-if="(pendingVenueByMerchant[row.merchantId] ?? 0) > 0"
              class="inline-flex h-5 items-center whitespace-nowrap rounded-badge border border-status-warning-border bg-status-warning-bg px-1.5 text-[11px] font-medium text-status-warning-text num-tabular"
            >
              待审场馆 {{ pendingVenueByMerchant[row.merchantId] }}
            </span>
          </div>
        </template>

        <template #cell-reason="{ row }">
          <span class="text-xs text-ink-secondary line-clamp-2">{{ row.reviewReason || '—' }}</span>
        </template>

        <template #cell-actions="{ row }">
          <div class="inline-flex items-center justify-end gap-1.5">
            <AppButton size="sm" variant="secondary" @click="openMerchantDossier(row)">
              <template #icon><Building2 class="h-3 w-3" :stroke-width="1.5" /></template>
              卷宗与场馆
            </AppButton>
            <template v-if="row.merchantStatus === 'PENDING'">
              <AppButton
                size="sm"
                variant="primary"
                @click="openGovernanceAction({ kind: 'APPROVE_MERCHANT', target: row })"
              >
                通过
              </AppButton>
              <AppButton
                size="sm"
                variant="danger-outline"
                @click="openGovernanceAction({ kind: 'REJECT_MERCHANT', target: row })"
              >
                驳回
              </AppButton>
            </template>
            <AppButton
              v-else-if="row.merchantStatus === 'ACTIVE'"
              size="sm"
              variant="danger-outline"
              @click="openGovernanceAction({ kind: 'DISABLE_MERCHANT', target: row })"
            >
              停用
            </AppButton>
            <AppButton
              v-else-if="row.merchantStatus === 'DISABLED'"
              size="sm"
              variant="primary"
              @click="openGovernanceAction({ kind: 'ENABLE_MERCHANT', target: row })"
            >
              恢复启用
            </AppButton>
          </div>
        </template>
      </AppDataTable>
    </section>

    <!-- Right-Side Merchant Dossier Drawer (Replaces Cramped Nested Table) -->
    <AppDrawer
      v-model:open="dossierOpen"
      :title="dossierMerchant?.businessName || '商家卷宗'"
      :subtitle="dossierMerchant ? `商家 ID ${dossierMerchant.merchantId}` : ''"
      size="lg"
    >
      <div v-if="dossierMerchant" class="space-y-5 text-[13px]">
        <!-- Status & Quick Actions Card -->
        <div class="rounded-card border border-border-subtle bg-surface-subtle p-4 space-y-3">
          <div class="flex items-center justify-between gap-3">
            <StatusBadge
              :label="MERCHANT_STATUS_SPEC[dossierMerchant.merchantStatus].label"
              :tone="MERCHANT_STATUS_SPEC[dossierMerchant.merchantStatus].tone"
            />
            <div class="flex items-center gap-1.5">
              <template v-if="dossierMerchant.merchantStatus === 'PENDING'">
                <AppButton
                  size="sm"
                  variant="primary"
                  @click="openGovernanceAction({ kind: 'APPROVE_MERCHANT', target: dossierMerchant })"
                >
                  通过入驻
                </AppButton>
                <AppButton
                  size="sm"
                  variant="danger-outline"
                  @click="openGovernanceAction({ kind: 'REJECT_MERCHANT', target: dossierMerchant })"
                >
                  驳回
                </AppButton>
              </template>
              <AppButton
                v-else-if="dossierMerchant.merchantStatus === 'ACTIVE'"
                size="sm"
                variant="danger-outline"
                @click="openGovernanceAction({ kind: 'DISABLE_MERCHANT', target: dossierMerchant })"
              >
                停用主体
              </AppButton>
              <AppButton
                v-else-if="dossierMerchant.merchantStatus === 'DISABLED'"
                size="sm"
                variant="primary"
                @click="openGovernanceAction({ kind: 'ENABLE_MERCHANT', target: dossierMerchant })"
              >
                恢复启用
              </AppButton>
            </div>
          </div>

          <dl class="grid grid-cols-2 gap-3 border-t border-border-subtle pt-3 text-xs">
            <div>
              <dt class="text-ink-muted">联系人</dt>
              <dd class="mt-0.5 font-medium text-ink">{{ dossierMerchant.contactName }}</dd>
            </div>
            <div>
              <dt class="text-ink-muted">联系电话</dt>
              <dd class="mt-0.5 font-medium text-ink num-tabular">{{ dossierMerchant.contactPhone }}</dd>
            </div>
            <div>
              <dt class="text-ink-muted">申请人用户 ID</dt>
              <dd class="mt-0.5 font-mono-code text-ink-secondary">{{ dossierMerchant.applicantUserId }}</dd>
            </div>
            <div>
              <dt class="text-ink-muted">最近更新时间</dt>
              <dd class="mt-0.5 text-ink-secondary num-tabular">{{ formatDateTime(dossierMerchant.updatedAt) }}</dd>
            </div>
            <div class="col-span-2">
              <dt class="text-ink-muted">最近审核 / 治理说明</dt>
              <dd class="mt-0.5 text-ink-secondary leading-relaxed">
                {{ dossierMerchant.reviewReason || '无' }}
              </dd>
            </div>
          </dl>
        </div>

        <!-- Associated Venues List -->
        <section
          v-if="dossierMerchant.merchantStatus === 'ACTIVE' || dossierMerchant.merchantStatus === 'DISABLED'"
          class="space-y-3"
        >
          <div class="flex items-center justify-between gap-2">
            <h3 class="text-xs font-semibold text-ink">
              旗下场馆列表（共 {{ dossierVenues.length }} 家）
            </h3>
            <AppButton
              size="sm"
              variant="ghost"
              :loading="dossierVenuesLoading"
              @click="fetchDossierVenues(dossierMerchant.merchantId)"
            >
              <template #icon><RefreshCw class="h-3 w-3" :stroke-width="1.5" /></template>
              刷新
            </AppButton>
          </div>

          <div v-if="dossierVenuesLoading" class="space-y-2.5">
            <AppSkeleton v-for="i in 3" :key="`dv-${i}`" height="72px" rounded="md" />
          </div>

          <AppInlineAlert
            v-else-if="dossierVenuesError"
            tone="danger"
            compact
            :description="dossierVenuesError"
          >
            <template #actions>
              <AppButton size="sm" variant="secondary" @click="fetchDossierVenues(dossierMerchant.merchantId)">
                重试
              </AppButton>
            </template>
          </AppInlineAlert>

          <AppEmptyState
            v-else-if="dossierVenues.length === 0"
            compact
            title="该商家尚未创建任何场馆"
            description="待商家在工作台提交场馆资料后将自动展示在此。"
          />

          <div v-else class="space-y-2.5">
            <div
              v-for="v in dossierVenues"
              :key="v.venueId"
              class="rounded-card border border-border-subtle bg-surface p-3.5 space-y-2 hover:border-border-strong transition-colors"
            >
              <div class="flex items-start justify-between gap-2">
                <div class="min-w-0">
                  <button
                    type="button"
                    class="font-semibold text-ink hover:underline text-left line-clamp-1"
                    @click="goToAdminVenueDetail(v)"
                  >
                    {{ v.venueName }}
                  </button>
                  <div class="mt-0.5 text-xs text-ink-muted line-clamp-1">
                    {{ formatLocation(v) }} · {{ v.address }}
                  </div>
                </div>
                <AppButton size="sm" variant="secondary" @click="goToAdminVenueDetail(v)">
                  <template #icon><ExternalLink class="h-3 w-3" :stroke-width="1.5" /></template>
                  监管详情
                </AppButton>
              </div>

              <div class="flex flex-wrap items-center justify-between gap-2 pt-1 border-t border-border-subtle">
                <div class="flex flex-wrap gap-1">
                  <span
                    v-for="sport in v.sportTypes"
                    :key="sport"
                    class="inline-flex h-5 items-center rounded-badge border border-border-subtle bg-surface-subtle px-1.5 text-[11px] text-ink-secondary"
                  >
                    {{ SPORT_TYPE_LABEL_MAP[sport] ?? sport }}
                  </span>
                </div>
                <div class="flex items-center gap-1.5">
                  <StatusBadge
                    compact
                    :label="VENUE_REVIEW_STATUS_SPEC[v.reviewStatus].label"
                    :tone="VENUE_REVIEW_STATUS_SPEC[v.reviewStatus].tone"
                  />
                  <StatusBadge
                    compact
                    :label="VENUE_STATUS_SPEC[v.venueStatus].label"
                    :tone="VENUE_STATUS_SPEC[v.venueStatus].tone"
                  />
                </div>
              </div>
            </div>
          </div>
        </section>

        <AppInlineAlert
          v-else
          tone="info"
          compact
          description="商家入驻通过前尚无名下场馆数据，审核通过后可在卷宗内查看并监管其全部场馆。"
        />

        <!-- Audit & Governance Timeline -->
        <section class="space-y-2.5 pt-2 border-t border-border-subtle">
          <h3 class="text-xs font-semibold text-ink">审核与治理轨迹</h3>
          <AuditTimeline :items="dossierTimelineItems" />
        </section>
      </div>
    </AppDrawer>

    <!-- High-Risk Governance Action Confirmation Modal (Explicit Impact Warning + Non-Whitespace Audit Reason) -->
    <AppModal
      v-model:open="actionModalOpen"
      :title="actionMeta.title"
      :subtitle="actionMeta.subtitle"
      width="md"
      :busy="actionSubmitting"
    >
      <form id="admin-governance-form" class="space-y-4" novalidate @submit.prevent="submitGovernanceAction">
        <AppInlineAlert
          :tone="actionMeta.warningTone"
          compact
          :description="actionMeta.impactWarning"
        />

        <AppInlineAlert v-if="actionSubmitError" tone="danger" compact :description="actionSubmitError" />

        <AppTextarea
          id="admin-audit-reason"
          v-model="actionReason"
          label="审核 / 治理原因说明（写入平台审计留档）"
          placeholder="请填写明确、可追溯的处理依据（最多 512 字，不可仅输入空格）"
          hint="该说明将同步反馈至商家端并记入审计日志"
          :error="actionReasonError"
          :rows="4"
          :maxlength="512"
          required
          @update:model-value="actionReasonError = ''"
        />
      </form>

      <template #footer>
        <AppButton variant="ghost" :disabled="actionSubmitting" @click="actionModalOpen = false">
          取消
        </AppButton>
        <AppButton
          type="submit"
          form="admin-governance-form"
          :variant="actionMeta.confirmVariant"
          :loading="actionSubmitting"
        >
          {{ actionMeta.confirmText }}
        </AppButton>
      </template>
    </AppModal>
  </div>
</template>

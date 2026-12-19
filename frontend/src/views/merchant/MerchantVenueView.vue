<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import {
  ChevronRight,
  ExternalLink,
  Plus,
  RefreshCw,
  SlidersHorizontal,
} from 'lucide-vue-next';
import {
  AppButton,
  AppConfirmModal,
  AppDataTable,
  AppEmptyState,
  AppMetricStrip,
  AppPageHeader,
  AppTabs,
  StatusBadge,
  type DataTableColumn,
  type MetricStripItem,
  type TabItem,
} from '@/components/ui';
import {
  GovernanceAppealModalV2,
  OrderReadonlyDrawerV2,
  VenueFormDrawerV2,
} from '@/components/v2';
import {
  useMerchantDashboard,
  type MerchantVenueQuickFilter,
} from '@/composables/useMerchantDashboard';
import {
  resolveOrderCompositeStatusSpec,
  VENUE_REVIEW_STATUS_SPEC,
  VENUE_STATUS_SPEC,
} from '@/domain/statusRegistry';
import { formatUtcDateTimeInZone } from '@/types/booking';
import { formatCourtDisplayName } from '@/types/court';
import { SPORT_TYPE_LABEL_MAP, type VenueSummary } from '@/types/venue';
import { formatConsumerPrice } from '@/utils/venueBookingView';

const router = useRouter();

const {
  merchantStore,
  isMerchantDisabled,
  loadingVenues,
  venuesError,
  totalVenuesCount,
  openVenuesCount,
  pendingReviewVenuesCount,
  forcedOfflineVenuesCount,
  quickFilter,
  filteredVenues,
  pagedVenues,
  page,
  pageSize,
  loadingOrders,
  ordersError,
  recentOrders,
  totalOrdersCount,
  todayOrdersCount,
  orderDrawerOpen,
  orderDetailLoading,
  orderDetailError,
  activeOrderDetail,
  statusConfirmOpen,
  statusTargetVenue,
  statusNextValue,
  statusUpdating,
  setQuickFilter,
  hasPendingAppeal,
  canQuickSwitchStatus,
  fetchVenuesAndAppeals,
  fetchOrdersOverview,
  refreshAll,
  openOrderDetail,
  retryOrderDetail,
  requestVenueStatusSwitch,
  confirmVenueStatusSwitch,
} = useMerchantDashboard();

const venueDrawerOpen = ref(false);
const appealModalOpen = ref(false);
const appealTargetVenue = ref<VenueSummary | null>(null);

const filterTabs: TabItem<MerchantVenueQuickFilter>[] = [
  { key: 'ALL', label: '全部场馆' },
  { key: 'OPEN', label: '营业中' },
  { key: 'PENDING', label: '待审核' },
  { key: 'FORCED_OFFLINE', label: '强制下架' },
  { key: 'OFFLINE', label: '未上架 / 暂停' },
];

const venueColumns: DataTableColumn[] = [
  { key: 'venue', label: '场馆与地址', minWidth: '240px' },
  { key: 'sports', label: '运动项目', minWidth: '120px' },
  { key: 'reviewStatus', label: '审核状态', width: '116px', nowrap: true },
  { key: 'venueStatus', label: '运营状态', width: '124px', nowrap: true },
  { key: 'actions', label: '操作', align: 'right', width: '220px', nowrap: true },
];

const orderColumns: DataTableColumn[] = [
  { key: 'orderNo', label: '订单编号', minWidth: '170px', nowrap: true },
  { key: 'user', label: '下单用户', width: '120px', nowrap: true },
  { key: 'venue', label: '场馆与场地', minWidth: '200px' },
  { key: 'schedule', label: '预约日期与时长', width: '132px', numeric: true, nowrap: true },
  { key: 'amount', label: '订单总额', align: 'right', width: '112px', numeric: true, nowrap: true },
  { key: 'status', label: '业务状态', width: '124px', nowrap: true },
  { key: 'actions', label: '操作', align: 'right', width: '88px', nowrap: true },
];

const metricItems = computed<MetricStripItem[]>(() => [
  {
    key: 'open-venues',
    label: '营业中场馆',
    value: openVenuesCount.value,
    hint: `共 ${totalVenuesCount.value} 家`,
    tone: openVenuesCount.value > 0 ? 'success' : 'default',
    clickable: true,
  },
  {
    key: 'today-orders',
    label: '今日预约订单',
    value: todayOrdersCount.value,
    hint: `累计 ${totalOrdersCount.value} 笔`,
    tone: 'default',
    clickable: true,
  },
  {
    key: 'pending-review',
    label: '待审核场馆',
    value: pendingReviewVenuesCount.value,
    hint: pendingReviewVenuesCount.value > 0 ? '等待平台核验' : '无待审',
    tone: pendingReviewVenuesCount.value > 0 ? 'warning' : 'default',
    clickable: true,
  },
  {
    key: 'forced-offline',
    label: '平台强制下架',
    value: forcedOfflineVenuesCount.value,
    hint: forcedOfflineVenuesCount.value > 0 ? '需整改申诉' : '状态正常',
    tone: forcedOfflineVenuesCount.value > 0 ? 'danger' : 'default',
    clickable: true,
  },
]);

function handleMetricSelect(key: string): void {
  if (key === 'open-venues') setQuickFilter('OPEN');
  else if (key === 'pending-review') setQuickFilter('PENDING');
  else if (key === 'forced-offline') setQuickFilter('FORCED_OFFLINE');
  else if (key === 'today-orders') void router.push('/merchant/orders');
}

function formatLocation(row: VenueSummary): string {
  const parts = [row.province, row.city, row.district].filter((p): p is string => Boolean(p && p.trim()));
  return [...new Set(parts)].join(' · ');
}

function goToVenueDetail(row: VenueSummary): void {
  void router.push(`/merchant/venues/${row.venueId}`);
}

function openCreateVenueDrawer(): void {
  if (isMerchantDisabled.value) return;
  venueDrawerOpen.value = true;
}

function openVenueAppealModal(row: VenueSummary): void {
  appealTargetVenue.value = row;
  appealModalOpen.value = true;
}

const statusConfirmDesc = computed(() => {
  const target = statusTargetVenue.value;
  if (!target) return '';
  if (statusNextValue.value === 'OPEN') {
    return `确定将「${target.venueName}」开启营业吗？开启后该场馆将立即对消费端展示并开放预约（请确保已配置场地、周排期与价格规则）。`;
  }
  if (statusNextValue.value === 'PAUSED') {
    return `确定将「${target.venueName}」切换为暂停营业吗？暂停期间消费端仍可查看场馆与排期，但无法提交新预约。`;
  }
  return `确定将「${target.venueName}」下架吗？下架后该场馆将从消费端发现列表中隐藏。`;
});

onMounted(() => {
  void merchantStore.fetchMyMerchant();
  void fetchVenuesAndAppeals();
  void fetchOrdersOverview();
});
</script>

<template>
  <div class="space-y-5">
    <!-- Page Header -->
    <AppPageHeader
      title="经营概览"
      subtitle="管理名下场馆的审核状态、营业开关与近期预约订单明细"
    >
      <template #actions>
        <AppButton
          size="md"
          variant="secondary"
          :loading="loadingVenues || loadingOrders"
          @click="refreshAll"
        >
          <template #icon><RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" /></template>
          刷新数据
        </AppButton>

        <span :title="isMerchantDisabled ? '商家主体已停用，暂不可新增场馆' : undefined">
          <AppButton
            size="md"
            variant="primary"
            :disabled="isMerchantDisabled"
            @click="openCreateVenueDrawer"
          >
            <template #icon><Plus class="h-4 w-4" :stroke-width="1.75" /></template>
            新增场馆
          </AppButton>
        </span>
      </template>
    </AppPageHeader>

    <!-- Compact Hairline Metric Strip (100% Real API Data, Zero Fake KPI Cards) -->
    <AppMetricStrip
      :items="metricItems"
      :loading="loadingVenues && loadingOrders"
      @select="handleMetricSelect"
    />

    <!-- Primary Section: Venues Management Table -->
    <section class="rounded-card border border-border-subtle bg-surface overflow-hidden">
      <div class="flex items-center justify-between gap-3 border-b border-border-subtle px-4 py-3">
        <AppTabs
          :model-value="quickFilter"
          :items="filterTabs"
          variant="pill"
          aria-label="场馆状态筛选"
          @change="(key) => setQuickFilter(key as MerchantVenueQuickFilter)"
        />

        <span class="text-xs text-ink-muted num-tabular">
          当前显示 {{ filteredVenues.length }} / {{ totalVenuesCount }} 家场馆
        </span>
      </div>

      <AppDataTable
        :columns="venueColumns"
        :rows="pagedVenues"
        row-key="venueId"
        :loading="loadingVenues"
        :skeleton-rows="4"
        :error="venuesError"
        error-title="加载名下场馆失败"
        :page="page"
        :page-size="pageSize"
        :total="filteredVenues.length"
        @retry="fetchVenuesAndAppeals"
        @update:page="page = $event"
      >
        <template #empty>
          <AppEmptyState
            :title="quickFilter === 'ALL' ? '尚未创建任何场馆' : '当前筛选条件下暂无场馆'"
            :description="
              quickFilter !== 'ALL'
                ? '可切换其他状态标签或查看全部场馆。'
                : isMerchantDisabled
                  ? '商家主体当前已停用，请先完成主体恢复申诉后再创建场馆。'
                  : '创建首家场馆并完成审核后，即可配置场地、周排期与分时价格规则。'
            "
          >
            <template #actions>
              <AppButton v-if="quickFilter !== 'ALL'" size="sm" variant="secondary" @click="setQuickFilter('ALL')">
                查看全部场馆
              </AppButton>
              <AppButton
                v-else-if="!isMerchantDisabled"
                size="sm"
                variant="primary"
                @click="openCreateVenueDrawer"
              >
                新增首家场馆
              </AppButton>
            </template>
          </AppEmptyState>
        </template>

        <template #cell-venue="{ row }">
          <button
            type="button"
            class="text-left font-semibold text-ink hover:text-brand transition-colors line-clamp-1"
            @click="goToVenueDetail(row)"
          >
            {{ row.venueName }}
          </button>
          <div class="mt-0.5 text-xs text-ink-muted line-clamp-1">
            {{ formatLocation(row) }} · {{ row.address }}
          </div>
          <div
            v-if="row.venueStatus === 'FORCED_OFFLINE' && row.statusReason"
            class="mt-1 text-xs text-status-danger-text line-clamp-2"
          >
            强下架原因：{{ row.statusReason }}
          </div>
          <div
            v-else-if="row.reviewStatus === 'REJECTED' && row.statusReason"
            class="mt-1 text-xs text-status-warning-text line-clamp-2"
          >
            驳回原因：{{ row.statusReason }}
          </div>
        </template>

        <template #cell-sports="{ row }">
          <div class="flex flex-wrap gap-1">
            <span
              v-for="sport in row.sportTypes"
              :key="sport"
              class="inline-flex h-5 items-center whitespace-nowrap rounded-badge border border-border-subtle bg-surface-subtle px-1.5 text-[11px] font-medium text-ink-secondary"
            >
              {{ SPORT_TYPE_LABEL_MAP[sport] ?? sport }}
            </span>
          </div>
        </template>

        <template #cell-reviewStatus="{ row }">
          <StatusBadge :spec="VENUE_REVIEW_STATUS_SPEC[row.reviewStatus]" :label="VENUE_REVIEW_STATUS_SPEC[row.reviewStatus]?.label ?? row.reviewStatus" />
        </template>

        <template #cell-venueStatus="{ row }">
          <StatusBadge :spec="VENUE_STATUS_SPEC[row.venueStatus]" :label="VENUE_STATUS_SPEC[row.venueStatus]?.label ?? row.venueStatus" />
        </template>

        <template #cell-actions="{ row }">
          <div class="inline-flex items-center justify-end gap-2">
            <template v-if="row.venueStatus === 'FORCED_OFFLINE' && !isMerchantDisabled">
              <StatusBadge
                v-if="hasPendingAppeal(row.venueId)"
                compact
                tone="warning"
                label="申诉审核中"
              />
              <AppButton
                v-else
                size="sm"
                variant="danger-outline"
                @click="openVenueAppealModal(row)"
              >
                整改申诉
              </AppButton>
            </template>

            <template v-else-if="canQuickSwitchStatus(row)">
              <AppButton
                v-if="row.venueStatus !== 'OPEN'"
                size="sm"
                variant="ghost"
                @click="requestVenueStatusSwitch(row, 'OPEN')"
              >
                开启营业
              </AppButton>
              <AppButton
                v-else
                size="sm"
                variant="ghost"
                @click="requestVenueStatusSwitch(row, 'PAUSED')"
              >
                暂停营业
              </AppButton>
            </template>

            <AppButton size="sm" variant="secondary" @click="goToVenueDetail(row)">
              <template #icon><SlidersHorizontal class="h-3 w-3" :stroke-width="1.5" /></template>
              {{ isMerchantDisabled ? '查看详情' : '场馆配置' }}
            </AppButton>
          </div>
        </template>
      </AppDataTable>
    </section>

    <!-- Secondary Section: Recent Merchant Orders (Read-Only, Real Data) -->
    <section class="rounded-card border border-border-subtle bg-surface overflow-hidden">
      <div class="flex items-center justify-between gap-3 border-b border-border-subtle px-4 py-3">
        <div>
          <h2 class="text-sm font-semibold text-ink">最新预约订单</h2>
          <p class="text-xs text-ink-muted mt-0.5">
            实时同步归属本商家的预约订单，点击单号或「详情」查看逐片时段价格与支付记录
          </p>
        </div>
        <AppButton size="sm" variant="ghost" @click="router.push('/merchant/orders')">
          全部订单
          <ChevronRight class="h-3.5 w-3.5" :stroke-width="1.5" />
        </AppButton>
      </div>

      <AppDataTable
        :columns="orderColumns"
        :rows="recentOrders"
        row-key="orderId"
        :loading="loadingOrders"
        :skeleton-rows="3"
        :error="ordersError"
        error-title="加载商家近期订单失败"
        @retry="fetchOrdersOverview"
      >
        <template #empty>
          <AppEmptyState
            compact
            title="暂无预约订单"
            description="场馆开启营业并配置好排期与分时价格后，用户下单记录将在此实时呈现。"
          />
        </template>

        <template #cell-orderNo="{ row }">
          <button
            type="button"
            class="font-mono-code text-xs font-medium text-ink hover:text-brand"
            @click="openOrderDetail(row.orderId)"
          >
            {{ row.orderNo }}
          </button>
          <div class="text-[11px] text-ink-muted num-tabular">
            {{ formatUtcDateTimeInZone(row.createdAt, row.venueZoneId) }}
          </div>
        </template>

        <template #cell-user="{ row }">
          <span class="text-ink">{{ row.userNickname || '运动会员' }}</span>
        </template>

        <template #cell-venue="{ row }">
          <div class="font-medium text-ink line-clamp-1">{{ row.venueNameSnapshot }}</div>
          <div class="text-xs text-ink-muted whitespace-nowrap">
            {{ SPORT_TYPE_LABEL_MAP[row.sportTypeSnapshot] ?? row.sportTypeSnapshot }} ·
            {{ formatCourtDisplayName(row.sportTypeSnapshot, row.courtCodeSnapshot) }}
          </div>
        </template>

        <template #cell-schedule="{ row }">
          <div class="text-ink">{{ row.businessDate }}</div>
          <div class="text-xs text-ink-muted">共 {{ row.slotCount }} 小时</div>
        </template>

        <template #cell-amount="{ row }">
          <span class="font-semibold text-ink">{{ formatConsumerPrice(row.totalAmount) }}</span>
        </template>

        <template #cell-status="{ row }">
          <StatusBadge
            :spec="resolveOrderCompositeStatusSpec(row.orderStatus, row.closeReason, row.refundStatus)"
          />
        </template>

        <template #cell-actions="{ row }">
          <AppButton size="sm" variant="ghost" @click="openOrderDetail(row.orderId)">
            <template #icon><ExternalLink class="h-3 w-3" :stroke-width="1.5" /></template>
            详情
          </AppButton>
        </template>
      </AppDataTable>
    </section>

    <!-- Create Venue Right-Side Drawer -->
    <VenueFormDrawerV2
      v-model:open="venueDrawerOpen"
      :venue="null"
      @success="fetchVenuesAndAppeals"
    />

    <!-- Venue Appeal Modal -->
    <GovernanceAppealModalV2
      v-model:open="appealModalOpen"
      target-type="VENUE"
      :target-name="appealTargetVenue?.venueName || ''"
      :venue-id="appealTargetVenue?.venueId ?? null"
      :governance-reason="appealTargetVenue?.statusReason ?? null"
      :default-contact-name="merchantStore.profile?.contactName"
      :default-contact-phone="appealTargetVenue?.contactPhone || merchantStore.profile?.contactPhone"
      @submitted="fetchVenuesAndAppeals"
    />

    <!-- Read-Only Merchant Order Detail Drawer (strictly showUserId=false) -->
    <OrderReadonlyDrawerV2
      v-model:open="orderDrawerOpen"
      :loading="orderDetailLoading"
      :error="orderDetailError"
      :detail="activeOrderDetail"
      :show-user-id="false"
      title="商家订单详情（只读）"
      @retry="retryOrderDetail"
    />

    <!-- Quick Venue Status Switch Confirmation Modal -->
    <AppConfirmModal
      v-model:open="statusConfirmOpen"
      title="确认变更场馆营业状态"
      :description="statusConfirmDesc"
      confirm-text="确认切换"
      :busy="statusUpdating"
      @confirm="confirmVenueStatusSwitch"
    />
  </div>
</template>

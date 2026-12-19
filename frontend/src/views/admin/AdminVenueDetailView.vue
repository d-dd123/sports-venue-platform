<script setup lang="ts">
import { computed } from 'vue';
import {
  ArrowLeft,
  Building2,
  Clock,
  LayoutGrid,
  MapPin,
  Phone,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
} from 'lucide-vue-next';
import VenuePricingPanel from '@/components/pricing/VenuePricingPanel.vue';
import VenueSchedulePanel from '@/components/schedule/VenueSchedulePanel.vue';
import {
  AppButton,
  AppEmptyState,
  AppErrorState,
  AppInlineAlert,
  AppMetricStrip,
  AppModal,
  AppSelect,
  AppSkeleton,
  AppTabs,
  AppTextarea,
  StatusBadge,
  type MetricStripItem,
  type SelectOption,
  type TabItem,
} from '@/components/ui';
import {
  ADMIN_VENUE_ACTION_META,
  useAdminVenueDetail,
  type AdminVenueWorkspaceTab,
} from '@/composables/useAdminVenueDetail';
import {
  COURT_STATUS_SPEC,
  VENUE_REVIEW_STATUS_SPEC,
  VENUE_STATUS_SPEC,
} from '@/domain/statusRegistry';
import { formatCourtDisplayName, type CourtStatus } from '@/types/court';
import { SPORT_TYPE_LABEL_MAP, type SportType } from '@/types/venue';
import { formatDateTime, formatVenueRegion } from '@/utils/formatters';

const {
  loadingVenue,
  venueError,
  venue,
  loadingCourts,
  courtsError,
  courts,
  activeTab,
  setTab,
  activeSportTab,
  statusFilter,
  activeCourtCount,
  disabledCourtCount,
  sportTabItems,
  filteredCourts,
  actionModalOpen,
  actionSubmitting,
  actionMode,
  actionReason,
  actionReasonError,
  actionSubmitError,
  goBack,
  fetchVenue,
  refreshAll,
  openActionModal,
  submitAction,
} = useAdminVenueDetail();

const courtStatusFilterOptions: SelectOption<CourtStatus | 'ALL'>[] = [
  { label: '全部状态', value: 'ALL' },
  { label: '启用中', value: 'ACTIVE' },
  { label: '已停用', value: 'DISABLED' },
];

const metricItems = computed<MetricStripItem[]>(() => [
  {
    key: 'total-courts',
    label: '场地总数',
    value: courts.value.length,
    hint: '当前场馆登记场地',
  },
  {
    key: 'active-courts',
    label: '启用中场地',
    value: activeCourtCount.value,
    hint: activeCourtCount.value > 0 ? '参与可约时段计算' : '暂无启用场地',
    tone: activeCourtCount.value > 0 ? 'success' : 'warning',
  },
  {
    key: 'disabled-courts',
    label: '已停用场地',
    value: disabledCourtCount.value,
    hint: '不对外开放预约',
  },
  {
    key: 'sports',
    label: '已开通运动项目',
    value: venue.value?.sportTypes.length ?? 0,
    hint: venue.value?.sportTypes.map((s) => SPORT_TYPE_LABEL_MAP[s] ?? s).join(' / ') || '—',
  },
]);

const workspaceTabs = computed<TabItem<AdminVenueWorkspaceTab>[]>(() => [
  { key: 'courts', label: '场地核查', count: courts.value.length },
  { key: 'schedules', label: '营业排期（只读）' },
  { key: 'pricing', label: '分时价格规则（只读）' },
]);

const activeActionMeta = computed(() => ADMIN_VENUE_ACTION_META[actionMode.value]);

function formatSportLabel(sport: SportType): string {
  return SPORT_TYPE_LABEL_MAP[sport] ?? sport;
}
</script>

<template>
  <div class="space-y-4">
    <!-- Top Breadcrumb & Sync Action -->
    <div class="flex items-center justify-between gap-4">
      <div class="flex items-center gap-2 text-xs text-ink-muted">
        <button
          type="button"
          class="inline-flex items-center gap-1.5 font-medium text-ink-secondary hover:text-brand transition-colors"
          @click="goBack"
        >
          <ArrowLeft class="h-3.5 w-3.5" :stroke-width="1.75" aria-hidden="true" />
          <span>审核与监管</span>
        </button>
        <span>/</span>
        <span class="font-medium text-ink truncate max-w-[420px]">
          {{ venue?.venueName || '场馆详情与监管' }}
        </span>
      </div>

      <AppButton variant="ghost" size="sm" :loading="loadingVenue" @click="refreshAll">
        <template #icon>
          <RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
        </template>
        刷新核查数据
      </AppButton>
    </div>

    <!-- Load Error Gate -->
    <div v-if="venueError" class="rounded-card border border-border-subtle bg-surface p-6">
      <AppErrorState
        title="加载场馆监管详情失败"
        :description="venueError"
        @retry="fetchVenue"
      />
    </div>

    <!-- Loading Skeleton -->
    <section
      v-else-if="loadingVenue && !venue"
      class="rounded-card border border-border-subtle bg-surface p-5 space-y-4"
    >
      <div class="flex items-center justify-between">
        <div class="space-y-2">
          <AppSkeleton width="280px" height="22px" />
          <AppSkeleton width="460px" height="14px" />
        </div>
        <div class="flex gap-2">
          <AppSkeleton width="96px" height="32px" />
          <AppSkeleton width="96px" height="32px" />
        </div>
      </div>
    </section>

    <template v-else-if="venue">
      <!-- Compact Governance Venue Header -->
      <section class="rounded-card border border-border-subtle bg-surface px-5 py-4">
        <div class="flex items-start justify-between gap-6">
          <div class="min-w-0 space-y-2">
            <div class="flex flex-wrap items-center gap-2">
              <h1 class="text-lg font-semibold text-ink tracking-tight leading-snug">
                {{ venue.venueName }}
              </h1>
              <StatusBadge
                :label="`审核：${VENUE_REVIEW_STATUS_SPEC[venue.reviewStatus].label}`"
                :tone="VENUE_REVIEW_STATUS_SPEC[venue.reviewStatus].tone"
                :show-dot="VENUE_REVIEW_STATUS_SPEC[venue.reviewStatus].showDot"
                compact
              />
              <StatusBadge
                :label="VENUE_STATUS_SPEC[venue.venueStatus].label"
                :tone="VENUE_STATUS_SPEC[venue.venueStatus].tone"
                :show-dot="VENUE_STATUS_SPEC[venue.venueStatus].showDot"
                compact
              />
              <StatusBadge label="平台只读核查" tone="neutral" :show-dot="false" compact />
            </div>

            <div class="flex flex-wrap items-center gap-x-5 gap-y-1 text-xs text-ink-secondary">
              <span class="inline-flex items-center gap-1.5">
                <Building2 class="h-3.5 w-3.5 shrink-0 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
                <span>
                  所属商家：<strong class="font-medium text-ink">{{ venue.merchantName || '—' }}</strong>
                  <span class="ml-1 font-mono-code text-ink-muted">({{ venue.merchantId }})</span>
                </span>
              </span>
              <span class="inline-flex items-center gap-1.5 min-w-0">
                <MapPin class="h-3.5 w-3.5 shrink-0 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
                <span class="truncate">
                  {{ formatVenueRegion(venue.province, venue.city, venue.district) }} · {{ venue.address }}
                </span>
              </span>
              <span class="inline-flex items-center gap-1.5 num-tabular">
                <Phone class="h-3.5 w-3.5 shrink-0 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
                <span>{{ venue.contactPhone }}</span>
              </span>
              <span class="inline-flex items-center gap-1.5 font-mono-code text-ink-muted">
                <Clock class="h-3.5 w-3.5 shrink-0" :stroke-width="1.5" aria-hidden="true" />
                <span>{{ venue.zoneId }}</span>
              </span>
              <span class="font-mono-code text-ink-muted">场馆 ID: {{ venue.venueId }}</span>
            </div>

            <p v-if="venue.description" class="text-xs text-ink-muted leading-relaxed max-w-4xl">
              {{ venue.description }}
            </p>

            <div class="flex flex-wrap items-center gap-1.5 pt-0.5">
              <span class="text-[11px] text-ink-muted">已开通项目：</span>
              <span
                v-for="sport in venue.sportTypes"
                :key="sport"
                class="rounded-badge border border-border-subtle bg-surface-subtle px-2 py-0.5 text-[11px] font-medium text-ink-secondary"
              >
                {{ formatSportLabel(sport) }}
              </span>
            </div>
          </div>

          <!-- Governance Decisions -->
          <div class="flex items-center gap-2 shrink-0">
            <template v-if="venue.reviewStatus === 'PENDING'">
              <AppButton variant="primary" size="sm" @click="openActionModal('APPROVE')">
                <template #icon>
                  <ShieldCheck class="h-3.5 w-3.5" :stroke-width="1.75" aria-hidden="true" />
                </template>
                通过审核
              </AppButton>
              <AppButton variant="danger-outline" size="sm" @click="openActionModal('REJECT')">
                驳回审核
              </AppButton>
            </template>

            <AppButton
              v-if="venue.venueStatus !== 'FORCED_OFFLINE'"
              variant="danger-outline"
              size="sm"
              @click="openActionModal('FORCE_OFFLINE')"
            >
              <template #icon>
                <ShieldAlert class="h-3.5 w-3.5" :stroke-width="1.75" aria-hidden="true" />
              </template>
              强制下架
            </AppButton>
            <AppButton v-else variant="primary" size="sm" @click="openActionModal('RESTORE')">
              <template #icon>
                <ShieldCheck class="h-3.5 w-3.5" :stroke-width="1.75" aria-hidden="true" />
              </template>
              恢复上架
            </AppButton>
          </div>
        </div>
      </section>

      <!-- Active Governance / Rejection Reason Banner -->
      <AppInlineAlert
        v-if="
          venue.statusReason &&
          (venue.venueStatus === 'FORCED_OFFLINE' || venue.reviewStatus === 'REJECTED')
        "
        :tone="venue.venueStatus === 'FORCED_OFFLINE' ? 'danger' : 'warning'"
        :title="
          venue.venueStatus === 'FORCED_OFFLINE'
            ? '当前处于平台强制下架状态'
            : '最近一次审核已被驳回'
        "
        :description="venue.statusReason"
      />

      <!-- Compact Metric Strip (Replaces 4 bulky KPI cards) -->
      <AppMetricStrip :items="metricItems" :loading="loadingCourts && courts.length === 0" />

      <!-- URL-Synced Audit Tabs -->
      <AppTabs
        :model-value="activeTab"
        :items="workspaceTabs"
        variant="underline"
        aria-label="场馆监管核查切换"
        @change="(tab) => setTab(tab as AdminVenueWorkspaceTab)"
      />

      <!-- Tab 1: Readonly Court Audit Grid -->
      <section
        v-if="activeTab === 'courts'"
        class="rounded-card border border-border-subtle bg-surface"
      >
        <div
          class="flex items-center justify-between gap-4 border-b border-border-subtle px-5 py-3.5 rounded-t-card"
        >
          <div>
            <h2 class="text-sm font-semibold text-ink">场馆场地总览（只读核查）</h2>
            <p class="mt-0.5 text-xs text-ink-muted">
              核查该场馆下全部场地编号、所属运动项目及启停状态
            </p>
          </div>

          <div class="flex items-center gap-2 shrink-0">
            <div class="w-[128px]">
              <AppSelect
                :model-value="statusFilter"
                :options="courtStatusFilterOptions"
                size="sm"
                @update:model-value="(val) => { statusFilter = (val as CourtStatus | 'ALL') || 'ALL'; }"
              />
            </div>
            <AppButton variant="ghost" size="sm" :loading="loadingCourts" @click="refreshAll">
              <template #icon>
                <RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
              </template>
              刷新
            </AppButton>
          </div>
        </div>

        <!-- Sport Filter Bar -->
        <div
          v-if="sportTabItems.length > 0"
          class="flex flex-wrap items-center gap-1.5 border-b border-border-subtle bg-surface-subtle px-5 py-2.5"
        >
          <button
            type="button"
            :class="[
              'inline-flex items-center gap-1.5 h-7 rounded-control px-2.5 text-xs font-medium transition-colors',
              activeSportTab === 'ALL'
                ? 'bg-brand-soft text-brand font-semibold'
                : 'text-ink-secondary hover:bg-surface-hover hover:text-ink',
            ]"
            @click="activeSportTab = 'ALL'"
          >
            <span>全部项目</span>
            <span class="rounded px-1.5 py-0.5 text-[10px] leading-none bg-surface text-ink-muted num-tabular">
              {{ courts.length }}
            </span>
          </button>

          <button
            v-for="item in sportTabItems"
            :key="item.value"
            type="button"
            :class="[
              'inline-flex items-center gap-1.5 h-7 rounded-control px-2.5 text-xs font-medium transition-colors',
              activeSportTab === item.value
                ? 'bg-brand-soft text-brand font-semibold'
                : 'text-ink-secondary hover:bg-surface-hover hover:text-ink',
            ]"
            @click="activeSportTab = item.value"
          >
            <span>{{ item.label }}</span>
            <span class="rounded px-1.5 py-0.5 text-[10px] leading-none bg-surface text-ink-muted num-tabular">
              {{ item.count }}
            </span>
          </button>
        </div>

        <div v-if="courtsError" class="p-6">
          <AppErrorState
            title="加载场地列表失败"
            :description="courtsError"
            @retry="refreshAll"
          />
        </div>

        <div v-else-if="loadingCourts && courts.length === 0" class="p-5 grid grid-cols-4 gap-3">
          <div
            v-for="idx in 8"
            :key="idx"
            class="rounded-card border border-border-subtle p-4 space-y-2.5"
          >
            <div class="flex justify-between">
              <AppSkeleton width="52px" height="18px" />
              <AppSkeleton width="52px" height="18px" />
            </div>
            <AppSkeleton width="120px" height="20px" />
            <AppSkeleton width="140px" height="12px" />
          </div>
        </div>

        <div v-else-if="filteredCourts.length === 0" class="p-4">
          <AppEmptyState
            :title="courts.length === 0 ? '该场馆暂未配置任何场地' : '当前筛选条件下暂无场地'"
            :description="
              courts.length === 0
                ? '商家尚未向该场馆添加具体运动场地。'
                : '可切换运动项目或重置状态筛选条件。'
            "
            compact
          >
            <template #icon>
              <LayoutGrid class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
            </template>
            <template v-if="courts.length > 0" #actions>
              <AppButton
                variant="secondary"
                size="sm"
                @click="activeSportTab = 'ALL'; statusFilter = 'ALL'"
              >
                重置筛选
              </AppButton>
            </template>
          </AppEmptyState>
        </div>

        <div v-else class="p-5 grid grid-cols-4 gap-3">
          <article
            v-for="court in filteredCourts"
            :key="court.courtId"
            :class="[
              'rounded-card border border-border-subtle p-3.5 space-y-2.5',
              court.courtStatus === 'DISABLED' ? 'bg-surface-subtle/80 opacity-80' : 'bg-surface',
            ]"
          >
            <div class="flex items-center justify-between gap-2">
              <span
                class="rounded-badge border border-border-subtle bg-surface-subtle px-2 py-0.5 text-[11px] font-medium text-ink-secondary"
              >
                {{ formatSportLabel(court.sportType) }}
              </span>
              <StatusBadge
                :label="COURT_STATUS_SPEC[court.courtStatus].label"
                :tone="COURT_STATUS_SPEC[court.courtStatus].tone"
                :show-dot="COURT_STATUS_SPEC[court.courtStatus].showDot"
                compact
              />
            </div>

            <div>
              <div class="flex items-baseline gap-2">
                <span
                  class="rounded bg-surface-muted px-1.5 py-0.5 text-xs font-semibold text-ink font-mono-code"
                >
                  {{ court.courtCode }}
                </span>
                <h3 class="text-sm font-semibold text-ink truncate">
                  {{ formatCourtDisplayName(court.sportType, court.courtCode) }}
                </h3>
              </div>
              <p class="mt-1 text-[11px] text-ink-muted num-tabular">
                更新于 {{ formatDateTime(court.updatedAt, venue.zoneId) }}
              </p>
            </div>
          </article>
        </div>
      </section>

      <!-- Tab 2: Readonly Weekly & Special Schedules -->
      <VenueSchedulePanel v-else-if="activeTab === 'schedules'" :venue="venue" readonly />

      <!-- Tab 3: Readonly 7×24 Pricing Matrix -->
      <VenuePricingPanel
        v-else-if="activeTab === 'pricing'"
        :venue="venue"
        :courts="courts"
        readonly
      />
    </template>

    <!-- Governance Action Modal (Review / Force Offline / Restore) -->
    <AppModal
      v-model:open="actionModalOpen"
      :title="activeActionMeta.title"
      :subtitle="venue?.venueName"
      width="md"
      :busy="actionSubmitting"
    >
      <form id="admin-venue-action-form" class="space-y-4" novalidate @submit.prevent="submitAction">
        <div
          v-if="venue"
          class="rounded-card border border-border-subtle bg-surface-subtle px-4 py-3 text-xs space-y-1 text-ink-secondary"
        >
          <div>
            <span class="text-ink-muted">场馆名称：</span>
            <strong class="font-semibold text-ink">{{ venue.venueName }}</strong>
          </div>
          <div>
            <span class="text-ink-muted">所属商家：</span>
            <span class="text-ink">{{ venue.merchantName || '—' }}</span>
            <span class="ml-1 font-mono-code text-ink-muted">({{ venue.merchantId }})</span>
          </div>
          <div>
            <span class="text-ink-muted">所在地址：</span>
            <span>{{ formatVenueRegion(venue.province, venue.city, venue.district) }} · {{ venue.address }}</span>
          </div>
        </div>

        <AppInlineAlert
          :tone="activeActionMeta.tone === 'danger' ? 'danger' : 'info'"
          compact
          :description="activeActionMeta.impact"
        />

        <AppInlineAlert v-if="actionSubmitError" tone="danger" compact :description="actionSubmitError" />

        <AppTextarea
          id="admin-venue-reason"
          v-model="actionReason"
          label="审核 / 监管说明"
          :placeholder="activeActionMeta.placeholder"
          hint="将记入平台治理审计记录，并同步展示给对应商家"
          :rows="4"
          :maxlength="512"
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
          form="admin-venue-action-form"
          :variant="activeActionMeta.tone === 'danger' ? 'danger' : 'primary'"
          :loading="actionSubmitting"
        >
          {{ activeActionMeta.confirmText }}
        </AppButton>
      </template>
    </AppModal>
  </div>
</template>

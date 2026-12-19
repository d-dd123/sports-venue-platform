<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { onBeforeRouteLeave, useRouter } from 'vue-router';
import {
  AlertTriangle,
  ArrowLeft,
  CheckCircle2,
  ChevronDown,
  ChevronRight,
  Clock,
  LayoutGrid,
  MapPin,
  Pencil,
  Phone,
  Plus,
  RefreshCw,
} from 'lucide-vue-next';
import VenuePricingPanel from '@/components/pricing/VenuePricingPanel.vue';
import VenueSchedulePanel from '@/components/schedule/VenueSchedulePanel.vue';
import {
  AppButton,
  AppConfirmModal,
  AppEmptyState,
  AppErrorState,
  AppInlineAlert,
  AppInput,
  AppModal,
  AppSelect,
  AppSkeleton,
  AppTabs,
  StatusBadge,
  type SelectOption,
  type TabItem,
} from '@/components/ui';
import { GovernanceAppealModalV2, VenueFormDrawerV2 } from '@/components/v2';
import {
  TARGET_STATUS_META,
  useMerchantVenueDetail,
  type VenueWorkspaceTab,
} from '@/composables/useMerchantVenueDetail';
import {
  COURT_STATUS_SPEC,
  VENUE_REVIEW_STATUS_SPEC,
  VENUE_STATUS_SPEC,
} from '@/domain/statusRegistry';
import { useMerchantStore } from '@/stores/merchant';
import { formatCourtDisplayName, type CourtStatus } from '@/types/court';
import { SPORT_TYPE_LABEL_MAP, type SportType } from '@/types/venue';
import { formatDateTime, formatVenueRegion } from '@/utils/formatters';

const router = useRouter();
const merchantStore = useMerchantStore();

const {
  loadingVenue,
  venueError,
  venue,
  loadingCourts,
  courtsError,
  courts,
  pendingVenueAppeal,
  schedulesReadinessLoaded,
  pricingReadinessLoaded,
  hasConfiguredWeekly,
  openWeekdayCount,
  unpricedOperatingHoursCount,
  activeTab,
  setTab,
  activeSportTab,
  statusFilter,
  creatingCourt,
  venueDrawerOpen,
  appealModalOpen,
  statusUpdatingVenue,
  statusConfirmOpen,
  pendingTargetStatus,
  courtEditOpen,
  courtEditSubmitting,
  courtEditError,
  courtFieldErrors,
  editingCourt,
  courtEditForm,
  statusUpdatingCourtId,
  courtStatusConfirmOpen,
  pendingToggleCourt,
  isMerchantDisabled,
  isForcedOffline,
  canWriteVenue,
  canWriteCourts,
  isPanelReadonly,
  activeCourtCount,
  disabledCourtCount,
  sportTabItems,
  singleDirectSport,
  singleDirectNextCode,
  filteredCourts,
  fetchVenue,
  fetchCourts,
  refreshReadiness,
  fetchPendingVenueAppeal,
  refreshAll,
  requestVenueStatusChange,
  confirmVenueStatusChange,
  handleCreateCourt,
  openEditCourtModal,
  submitCourtEdit,
  requestToggleCourtStatus,
  confirmToggleCourtStatus,
} = useMerchantVenueDetail();

const schedulePanelRef = ref<InstanceType<typeof VenueSchedulePanel> | null>(null);

// Multi-sport quick-add court dropdown
const addCourtMenuOpen = ref(false);
const addCourtMenuRef = ref<HTMLElement | null>(null);

// Unsaved schedule guard modal
const unsavedGuardOpen = ref(false);
const pendingGuardAction = ref<
  { type: 'tab'; tab: VenueWorkspaceTab } | { type: 'route'; fullPath: string } | null
>(null);
let bypassRouteGuard = false;

const courtStatusFilterOptions: SelectOption<CourtStatus | 'ALL'>[] = [
  { label: '全部状态', value: 'ALL' },
  { label: '启用中', value: 'ACTIVE' },
  { label: '已停用', value: 'DISABLED' },
];

const sportSelectOptions = computed<SelectOption<SportType>[]>(() =>
  sportTabItems.value.map((item) => ({
    label: item.label,
    value: item.value,
  })),
);

const workspaceTabs = computed<TabItem<VenueWorkspaceTab>[]>(() => [
  { key: 'courts', label: '场地管理', count: courts.value.length },
  {
    key: 'schedules',
    label: '营业排期与特殊日期',
    count: schedulesReadinessLoaded.value && !hasConfiguredWeekly.value ? 1 : undefined,
    countTone: 'warning',
  },
  {
    key: 'pricing',
    label: '分时价格规则',
    count:
      hasConfiguredWeekly.value && pricingReadinessLoaded.value && unpricedOperatingHoursCount.value > 0
        ? unpricedOperatingHoursCount.value
        : undefined,
    countTone: 'warning',
  },
]);

function hasUnsavedScheduleEdits(): boolean {
  return Boolean(
    activeTab.value === 'schedules' && schedulePanelRef.value?.hasUnsavedChanges,
  );
}

function requestTabSwitch(nextTab: VenueWorkspaceTab): void {
  if (nextTab === activeTab.value) return;
  if (hasUnsavedScheduleEdits()) {
    pendingGuardAction.value = { type: 'tab', tab: nextTab };
    unsavedGuardOpen.value = true;
    return;
  }
  setTab(nextTab);
}

function confirmDiscardUnsavedAndProceed(): void {
  const action = pendingGuardAction.value;
  unsavedGuardOpen.value = false;
  pendingGuardAction.value = null;
  schedulePanelRef.value?.discardChanges();

  if (!action) return;
  if (action.type === 'tab') {
    setTab(action.tab);
  } else {
    bypassRouteGuard = true;
    void router.push(action.fullPath).finally(() => {
      bypassRouteGuard = false;
    });
  }
}

onBeforeRouteLeave((to) => {
  if (bypassRouteGuard) return true;
  if (hasUnsavedScheduleEdits()) {
    pendingGuardAction.value = { type: 'route', fullPath: to.fullPath };
    unsavedGuardOpen.value = true;
    return false;
  }
  return true;
});

function formatSportLabel(sport: SportType): string {
  return SPORT_TYPE_LABEL_MAP[sport] ?? sport;
}

function handleDropdownCreate(sport: SportType): void {
  addCourtMenuOpen.value = false;
  void handleCreateCourt(sport);
}

function handleDocumentClick(event: MouseEvent): void {
  if (addCourtMenuRef.value && !addCourtMenuRef.value.contains(event.target as Node)) {
    addCourtMenuOpen.value = false;
  }
}

async function handleVenueAppealSubmitted(): Promise<void> {
  await fetchPendingVenueAppeal();
}

onMounted(() => {
  document.addEventListener('click', handleDocumentClick);
});

onBeforeUnmount(() => {
  document.removeEventListener('click', handleDocumentClick);
});
</script>

<template>
  <div class="space-y-5">
    <!-- Top Breadcrumb Back Bar -->
    <div class="flex items-center justify-between gap-4">
      <div class="flex items-center gap-2 text-xs text-ink-muted">
        <button
          type="button"
          class="inline-flex items-center gap-1.5 font-medium text-ink-secondary hover:text-brand transition-colors"
          @click="router.push('/merchant')"
        >
          <ArrowLeft class="h-3.5 w-3.5" :stroke-width="1.75" aria-hidden="true" />
          <span>经营概览</span>
        </button>
        <span>/</span>
        <span class="font-medium text-ink truncate max-w-[360px]">
          {{ venue?.venueName || '场馆与场地配置' }}
        </span>
      </div>

      <AppButton variant="ghost" size="sm" :loading="loadingVenue" @click="refreshAll">
        <template #icon>
          <RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
        </template>
        同步场馆数据
      </AppButton>
    </div>

    <!-- Load Error Gate -->
    <div
      v-if="venueError"
      class="rounded-card border border-border-subtle bg-surface p-6"
    >
      <AppErrorState
        title="加载场馆资料失败"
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
          <AppSkeleton width="420px" height="14px" />
        </div>
        <div class="flex gap-2">
          <AppSkeleton width="108px" height="32px" />
          <AppSkeleton width="92px" height="32px" />
        </div>
      </div>
      <div class="grid grid-cols-3 gap-4 pt-2 border-t border-border-subtle">
        <AppSkeleton height="44px" />
        <AppSkeleton height="44px" />
        <AppSkeleton height="44px" />
      </div>
    </section>

    <template v-else-if="venue">
      <!-- Compact Venue Header Card -->
      <section class="rounded-card border border-border-subtle bg-surface overflow-hidden">
        <div class="flex items-start justify-between gap-6 px-5 py-4">
          <div class="min-w-0 space-y-2">
            <div class="flex flex-wrap items-center gap-2">
              <h1 class="text-lg font-semibold text-ink tracking-tight leading-snug">
                {{ venue.venueName }}
              </h1>
              <StatusBadge
                :label="VENUE_REVIEW_STATUS_SPEC[venue.reviewStatus].label"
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
            </div>

            <div class="flex flex-wrap items-center gap-x-5 gap-y-1 text-xs text-ink-secondary">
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
              <span class="font-mono-code text-ink-muted">ID: {{ venue.venueId }}</span>
            </div>

            <p v-if="venue.description" class="text-xs text-ink-muted leading-relaxed max-w-3xl">
              {{ venue.description }}
            </p>

            <div class="flex flex-wrap items-center gap-1.5 pt-0.5">
              <span class="text-[11px] text-ink-muted">经营项目：</span>
              <span
                v-for="sport in venue.sportTypes"
                :key="sport"
                class="rounded-badge border border-border-subtle bg-surface-subtle px-2 py-0.5 text-[11px] font-medium text-ink-secondary"
              >
                {{ formatSportLabel(sport) }}
              </span>
            </div>
          </div>

          <div class="flex items-center gap-2 shrink-0">
            <AppButton
              variant="secondary"
              size="sm"
              :disabled="!canWriteVenue"
              @click="venueDrawerOpen = true"
            >
              <template #icon>
                <Pencil class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
              </template>
              编辑资料
            </AppButton>

            <template
              v-if="venue.reviewStatus === 'APPROVED' && !isForcedOffline && !isMerchantDisabled"
            >
              <AppButton
                v-if="venue.venueStatus !== 'OPEN'"
                variant="primary"
                size="sm"
                :loading="statusUpdatingVenue && pendingTargetStatus === 'OPEN'"
                @click="requestVenueStatusChange('OPEN')"
              >
                开启营业
              </AppButton>
              <AppButton
                v-if="venue.venueStatus === 'OPEN'"
                variant="secondary"
                size="sm"
                :loading="statusUpdatingVenue && pendingTargetStatus === 'PAUSED'"
                @click="requestVenueStatusChange('PAUSED')"
              >
                暂停营业
              </AppButton>
              <AppButton
                v-if="venue.venueStatus !== 'OFFLINE'"
                variant="ghost"
                size="sm"
                :loading="statusUpdatingVenue && pendingTargetStatus === 'OFFLINE'"
                @click="requestVenueStatusChange('OFFLINE')"
              >
                下架场馆
              </AppButton>
            </template>
          </div>
        </div>

        <!-- Launch Readiness Strip (100% Real Backend Data, Zero Decorative KPI Cards) -->
        <div
          class="grid grid-cols-3 divide-x divide-border-subtle border-t border-border-subtle bg-surface-subtle"
        >
          <!-- Readiness 1: Active Courts -->
          <button
            type="button"
            class="group flex items-center justify-between gap-3 px-5 py-3 text-left transition-colors hover:bg-surface-hover"
            @click="requestTabSwitch('courts')"
          >
            <div class="flex items-center gap-2.5 min-w-0">
              <CheckCircle2
                v-if="activeCourtCount > 0"
                class="h-4 w-4 shrink-0 text-status-success-dot"
                :stroke-width="1.75"
                aria-hidden="true"
              />
              <AlertTriangle
                v-else
                class="h-4 w-4 shrink-0 text-status-warning-dot"
                :stroke-width="1.75"
                aria-hidden="true"
              />
              <div class="min-w-0">
                <div class="text-[11px] text-ink-muted">场地就绪度</div>
                <div class="text-[13px] font-semibold text-ink num-tabular truncate">
                  启用 {{ activeCourtCount }} / {{ courts.length }} 块
                  <span v-if="disabledCourtCount > 0" class="font-normal text-ink-muted">
                    （停用 {{ disabledCourtCount }}）
                  </span>
                </div>
              </div>
            </div>
            <ChevronRight
              class="h-4 w-4 shrink-0 text-ink-disabled group-hover:text-brand transition-colors"
              :stroke-width="1.5"
              aria-hidden="true"
            />
          </button>

          <!-- Readiness 2: Weekly Schedule -->
          <button
            type="button"
            class="group flex items-center justify-between gap-3 px-5 py-3 text-left transition-colors hover:bg-surface-hover"
            @click="requestTabSwitch('schedules')"
          >
            <div class="flex items-center gap-2.5 min-w-0">
              <CheckCircle2
                v-if="hasConfiguredWeekly"
                class="h-4 w-4 shrink-0 text-status-success-dot"
                :stroke-width="1.75"
                aria-hidden="true"
              />
              <AlertTriangle
                v-else
                class="h-4 w-4 shrink-0 text-status-warning-dot"
                :stroke-width="1.75"
                aria-hidden="true"
              />
              <div class="min-w-0">
                <div class="text-[11px] text-ink-muted">常规营业排期</div>
                <div class="text-[13px] font-semibold text-ink num-tabular truncate">
                  <template v-if="!schedulesReadinessLoaded">校验中...</template>
                  <template v-else-if="hasConfiguredWeekly">
                    已保存 · 一周 {{ openWeekdayCount }} 天营业
                  </template>
                  <template v-else>
                    <span class="text-status-warning-text">尚未保存整周排期</span>
                  </template>
                </div>
              </div>
            </div>
            <ChevronRight
              class="h-4 w-4 shrink-0 text-ink-disabled group-hover:text-brand transition-colors"
              :stroke-width="1.5"
              aria-hidden="true"
            />
          </button>

          <!-- Readiness 3: Pricing Coverage -->
          <button
            type="button"
            class="group flex items-center justify-between gap-3 px-5 py-3 text-left transition-colors hover:bg-surface-hover"
            @click="requestTabSwitch('pricing')"
          >
            <div class="flex items-center gap-2.5 min-w-0">
              <CheckCircle2
                v-if="
                  hasConfiguredWeekly &&
                  pricingReadinessLoaded &&
                  unpricedOperatingHoursCount === 0 &&
                  venue.sportTypes.length > 0
                "
                class="h-4 w-4 shrink-0 text-status-success-dot"
                :stroke-width="1.75"
                aria-hidden="true"
              />
              <AlertTriangle
                v-else
                class="h-4 w-4 shrink-0 text-status-warning-dot"
                :stroke-width="1.75"
                aria-hidden="true"
              />
              <div class="min-w-0">
                <div class="text-[11px] text-ink-muted">分时定价覆盖</div>
                <div class="text-[13px] font-semibold text-ink num-tabular truncate">
                  <template v-if="!pricingReadinessLoaded || !schedulesReadinessLoaded">
                    校验中...
                  </template>
                  <template v-else-if="!hasConfiguredWeekly">
                    待配置周排期后核验
                  </template>
                  <template v-else-if="unpricedOperatingHoursCount === 0">
                    全部营业时段已覆盖定价
                  </template>
                  <template v-else>
                    <span class="text-status-warning-text">
                      {{ unpricedOperatingHoursCount }} 个营业小时未定价 · 去补齐
                    </span>
                  </template>
                </div>
              </div>
            </div>
            <ChevronRight
              class="h-4 w-4 shrink-0 text-ink-disabled group-hover:text-brand transition-colors"
              :stroke-width="1.5"
              aria-hidden="true"
            />
          </button>
        </div>
      </section>

      <!-- Governance Alert: FORCED_OFFLINE -->
      <AppInlineAlert
        v-if="isForcedOffline"
        tone="danger"
        title="该场馆已被平台强制下架（场地、排期与定价已锁定为只读）"
      >
        <p class="mt-1 text-xs leading-relaxed">
          下架原因：{{ venue.statusReason || '平台管理员已强制下架该场馆，请核查整改后提交申诉。' }}
        </p>
        <p class="mt-1 text-xs opacity-90 leading-relaxed">
          <template v-if="isMerchantDisabled">
            当前商家主体亦处于停用状态，需先完成商家恢复申诉后，方可单独申诉该场馆。
          </template>
          <template v-else>
            您仍可点击右上角「编辑资料」完善基础信息；完成整改后提交申诉，通过后将恢复为「未上架」状态。
          </template>
        </p>

        <template #actions>
          <AppButton
            v-if="isMerchantDisabled"
            variant="secondary"
            size="sm"
            @click="router.push('/merchant/appeals')"
          >
            先前往申诉恢复商家
          </AppButton>
          <template v-else-if="pendingVenueAppeal">
            <StatusBadge label="整改申诉审核中" tone="warning" compact />
            <AppButton
              variant="secondary"
              size="sm"
              @click="router.push('/merchant/appeals')"
            >
              查看申诉记录
            </AppButton>
          </template>
          <template v-else>
            <AppButton variant="danger" size="sm" @click="appealModalOpen = true">
              提交整改申诉
            </AppButton>
            <AppButton
              variant="secondary"
              size="sm"
              @click="router.push('/merchant/appeals')"
            >
              申诉记录
            </AppButton>
          </template>
        </template>
      </AppInlineAlert>

      <!-- Governance Alert: Review REJECTED -->
      <AppInlineAlert
        v-else-if="venue.reviewStatus === 'REJECTED'"
        tone="warning"
        title="场馆审核未通过"
        :description="`驳回原因：${venue.statusReason || '请核查场馆基础资料是否符合平台要求。'}修改并保存场馆资料后将自动重新提交平台审核。`"
      >
        <template #actions>
          <AppButton
            variant="secondary"
            size="sm"
            :disabled="!canWriteVenue"
            @click="venueDrawerOpen = true"
          >
            编辑资料并重提
          </AppButton>
        </template>
      </AppInlineAlert>

      <!-- URL-Synchronized Workspace Tabs -->
      <AppTabs
        :model-value="activeTab"
        :items="workspaceTabs"
        variant="underline"
        aria-label="场馆经营配置切换"
        @change="(tab) => requestTabSwitch(tab as VenueWorkspaceTab)"
      />

      <!-- Tab 1: Courts Management -->
      <section
        v-if="activeTab === 'courts'"
        class="rounded-card border border-border-subtle bg-surface"
      >
        <div
          class="flex items-center justify-between gap-4 border-b border-border-subtle px-5 py-4 rounded-t-card"
        >
          <div class="min-w-0">
            <h2 class="text-[15px] font-semibold text-ink">场地管理</h2>
            <p class="mt-0.5 text-xs text-ink-muted">
              按运动项目自动递增分配 01、02 流水编号；停用场地不影响已生成的历史预约订单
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

            <AppButton
              variant="ghost"
              size="sm"
              :loading="loadingCourts"
              @click="fetchCourts"
            >
              <template #icon>
                <RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
              </template>
              刷新
            </AppButton>

            <!-- Direct quick-add button when single sport or filtered to a specific sport -->
            <AppButton
              v-if="singleDirectSport"
              variant="primary"
              size="sm"
              :loading="creatingCourt"
              :disabled="!canWriteCourts"
              @click="handleCreateCourt(singleDirectSport)"
            >
              <template #icon>
                <Plus class="h-3.5 w-3.5" :stroke-width="1.75" aria-hidden="true" />
              </template>
              新增{{ formatSportLabel(singleDirectSport) }}（{{ singleDirectNextCode }}号场）
            </AppButton>

            <!-- Multi-sport quick-add dropdown -->
            <div v-else ref="addCourtMenuRef" class="relative">
              <AppButton
                variant="primary"
                size="sm"
                :loading="creatingCourt"
                :disabled="!canWriteCourts || sportTabItems.length === 0"
                @click="addCourtMenuOpen = !addCourtMenuOpen"
              >
                <template #icon>
                  <Plus class="h-3.5 w-3.5" :stroke-width="1.75" aria-hidden="true" />
                </template>
                <span>新增场地</span>
                <ChevronDown class="ml-1 h-3.5 w-3.5" :stroke-width="1.75" aria-hidden="true" />
              </AppButton>

              <div
                v-if="addCourtMenuOpen"
                class="absolute right-0 mt-1.5 w-[228px] rounded-card border border-border-default bg-surface py-1"
                :style="{ boxShadow: 'var(--shadow-popover)', zIndex: 'var(--z-popover)' }"
                role="menu"
              >
                <button
                  v-for="item in sportTabItems"
                  :key="item.value"
                  type="button"
                  role="menuitem"
                  class="flex w-full items-center justify-between px-3 py-2 text-left text-xs text-ink hover:bg-surface-hover transition-colors"
                  @click="handleDropdownCreate(item.value)"
                >
                  <span class="font-medium">新增{{ item.label }}场地</span>
                  <span class="rounded bg-surface-muted px-1.5 py-0.5 text-[11px] text-ink-muted num-tabular">
                    {{ item.nextCode }}号场
                  </span>
                </button>
              </div>
            </div>
          </div>
        </div>

        <!-- Sport Filter Pills -->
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

        <!-- Courts Content -->
        <div v-if="courtsError" class="p-6">
          <AppErrorState
            title="加载场地列表失败"
            :description="courtsError"
            @retry="fetchCourts"
          />
        </div>

        <div v-else-if="loadingCourts && courts.length === 0" class="p-5 grid grid-cols-4 gap-3">
          <div
            v-for="idx in 8"
            :key="idx"
            class="rounded-card border border-border-subtle p-4 space-y-3"
          >
            <div class="flex justify-between">
              <AppSkeleton width="52px" height="18px" />
              <AppSkeleton width="56px" height="18px" />
            </div>
            <AppSkeleton width="120px" height="20px" />
            <AppSkeleton width="140px" height="12px" />
          </div>
        </div>

        <div v-else-if="filteredCourts.length === 0" class="p-4">
          <AppEmptyState
            :title="courts.length === 0 ? '该场馆暂未添加任何场地' : '当前筛选条件下暂无场地'"
            :description="
              courts.length === 0
                ? '点击右上角新增场地，系统将自动按项目分配流水编号。'
                : '请尝试切换运动项目或场地状态筛选条件。'
            "
            compact
          >
            <template #icon>
              <LayoutGrid class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
            </template>
            <template #actions>
              <AppButton
                v-if="courts.length === 0 && singleDirectSport && canWriteCourts"
                variant="primary"
                size="sm"
                :loading="creatingCourt"
                @click="handleCreateCourt(singleDirectSport)"
              >
                立即新增{{ formatSportLabel(singleDirectSport) }} {{ singleDirectNextCode }}号场
              </AppButton>
              <AppButton
                v-else-if="courts.length > 0"
                variant="secondary"
                size="sm"
                @click="activeSportTab = 'ALL'; statusFilter = 'ALL'"
              >
                重置筛选条件
              </AppButton>
            </template>
          </AppEmptyState>
        </div>

        <div v-else class="p-5 grid grid-cols-4 gap-3">
          <article
            v-for="court in filteredCourts"
            :key="court.courtId"
            :class="[
              'flex flex-col justify-between rounded-card border border-border-subtle p-3.5 transition-colors',
              court.courtStatus === 'DISABLED'
                ? 'bg-surface-subtle/80 opacity-80'
                : 'bg-surface hover:border-border-strong',
            ]"
          >
            <div class="space-y-2.5">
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
            </div>

            <div class="mt-3 flex items-center justify-between border-t border-border-subtle pt-2.5">
              <button
                type="button"
                :disabled="!canWriteCourts"
                class="text-xs font-medium text-brand hover:underline disabled:text-ink-disabled disabled:no-underline"
                @click="openEditCourtModal(court)"
              >
                编辑编号/项目
              </button>
              <button
                type="button"
                :disabled="!canWriteCourts || statusUpdatingCourtId === court.courtId"
                :class="[
                  'text-xs font-medium hover:underline disabled:text-ink-disabled disabled:no-underline',
                  court.courtStatus === 'ACTIVE'
                    ? 'text-status-warning-text'
                    : 'text-status-success-text',
                ]"
                @click="requestToggleCourtStatus(court)"
              >
                {{
                  statusUpdatingCourtId === court.courtId
                    ? '处理中...'
                    : court.courtStatus === 'ACTIVE'
                      ? '停用'
                      : '启用'
                }}
              </button>
            </div>
          </article>
        </div>
      </section>

      <!-- Tab 2: Weekly Schedules & Special Dates -->
      <VenueSchedulePanel
        v-else-if="activeTab === 'schedules'"
        ref="schedulePanelRef"
        :venue="venue"
        :readonly="isPanelReadonly"
        @updated="refreshReadiness"
      />

      <!-- Tab 3: 7×24 Pricing Matrix & Special Dates -->
      <VenuePricingPanel
        v-else-if="activeTab === 'pricing'"
        :venue="venue"
        :courts="courts"
        :readonly="isPanelReadonly"
        @updated="refreshReadiness"
      />
    </template>

    <!-- Edit Venue Info Right Drawer (Reuses VenueFormDrawerV2) -->
    <VenueFormDrawerV2
      v-model:open="venueDrawerOpen"
      :venue="venue"
      @success="refreshAll"
    />

    <!-- Edit Court Modal -->
    <AppModal
      v-model:open="courtEditOpen"
      title="编辑场地编号与所属项目"
      :subtitle="editingCourt ? formatCourtDisplayName(editingCourt.sportType, editingCourt.courtCode) : ''"
      width="sm"
      :busy="courtEditSubmitting"
    >
      <form id="court-edit-form" class="space-y-4" novalidate @submit.prevent="submitCourtEdit">
        <AppInlineAlert v-if="courtEditError" tone="danger" compact :description="courtEditError" />

        <AppSelect
          id="ce-sport"
          :model-value="courtEditForm.sportType"
          label="运动项目"
          placeholder="请选择运动项目"
          :options="sportSelectOptions"
          :error="courtFieldErrors.sportType"
          required
          @update:model-value="(val) => {
            courtEditForm.sportType = (val as SportType) || '';
            courtFieldErrors.sportType = '';
          }"
        />

        <AppInput
          id="ce-code"
          v-model="courtEditForm.courtCode"
          label="场地编号"
          placeholder="如：01、VIP-A（切换项目时留空自动顺延分配）"
          hint="最多 48 个字符；切换运动项目时若留空，系统将自动按目标项目递增编号"
          :maxlength="48"
          :error="courtFieldErrors.courtCode"
          @update:model-value="courtFieldErrors.courtCode = ''"
        />
      </form>

      <template #footer>
        <AppButton variant="ghost" :disabled="courtEditSubmitting" @click="courtEditOpen = false">
          取消
        </AppButton>
        <AppButton
          type="submit"
          form="court-edit-form"
          variant="primary"
          :loading="courtEditSubmitting"
        >
          保存修改
        </AppButton>
      </template>
    </AppModal>

    <!-- Venue Status Transition Confirm Modal -->
    <AppConfirmModal
      v-model:open="statusConfirmOpen"
      :title="pendingTargetStatus ? `确认${TARGET_STATUS_META[pendingTargetStatus].label}` : '确认状态变更'"
      :subtitle="venue?.venueName"
      :description="
        pendingTargetStatus && venue
          ? `确定将场馆「${venue.venueName}」切换为「${TARGET_STATUS_META[pendingTargetStatus].label}」吗？`
          : ''
      "
      :impact-warning="pendingTargetStatus ? TARGET_STATUS_META[pendingTargetStatus].impact : ''"
      :tone="pendingTargetStatus ? TARGET_STATUS_META[pendingTargetStatus].tone : 'primary'"
      :confirm-text="pendingTargetStatus ? TARGET_STATUS_META[pendingTargetStatus].label : '确认'"
      :busy="statusUpdatingVenue"
      @confirm="confirmVenueStatusChange"
    />

    <!-- Court Status Toggle Confirm Modal -->
    <AppConfirmModal
      v-model:open="courtStatusConfirmOpen"
      :title="pendingToggleCourt?.courtStatus === 'ACTIVE' ? '确认停用场地' : '确认启用场地'"
      :subtitle="
        pendingToggleCourt
          ? formatCourtDisplayName(pendingToggleCourt.sportType, pendingToggleCourt.courtCode)
          : ''
      "
      :description="
        pendingToggleCourt
          ? `确定要${pendingToggleCourt.courtStatus === 'ACTIVE' ? '停用' : '启用'}「${formatCourtDisplayName(pendingToggleCourt.sportType, pendingToggleCourt.courtCode)}」吗？`
          : ''
      "
      :impact-warning="
        pendingToggleCourt?.courtStatus === 'ACTIVE'
          ? '停用后该场地将不再出现在消费端可约矩阵中，已确认的历史预约订单不受影响。'
          : '启用后该场地将立即参与场馆可约时间片计算。'
      "
      :tone="pendingToggleCourt?.courtStatus === 'ACTIVE' ? 'warning' : 'primary'"
      :confirm-text="pendingToggleCourt?.courtStatus === 'ACTIVE' ? '确认停用' : '确认启用'"
      :busy="Boolean(statusUpdatingCourtId)"
      @confirm="confirmToggleCourtStatus"
    />

    <!-- Unsaved Weekly Schedule Leave Guard Modal -->
    <AppConfirmModal
      v-model:open="unsavedGuardOpen"
      title="常规营业排期有未保存的修改"
      description="您对常规星期营业排期做了修改但尚未点击「保存整周排期」。现在离开将丢失本次未保存的排期调整。"
      tone="warning"
      confirm-text="放弃修改并离开"
      cancel-text="留在此页继续编辑"
      @confirm="confirmDiscardUnsavedAndProceed"
    />

    <!-- Venue Governance Appeal Modal -->
    <GovernanceAppealModalV2
      v-if="venue"
      v-model:open="appealModalOpen"
      target-type="VENUE"
      :target-name="venue.venueName"
      :venue-id="venue.venueId"
      :governance-reason="venue.statusReason"
      :default-contact-name="merchantStore.profile?.contactName"
      :default-contact-phone="venue.contactPhone || merchantStore.profile?.contactPhone"
      @submitted="handleVenueAppealSubmitted"
    />
  </div>
</template>

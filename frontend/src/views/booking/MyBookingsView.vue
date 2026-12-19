<script setup lang="ts">
import {
  Calendar,
  ChevronRight,
  Clock,
  ReceiptText,
  RefreshCw,
} from 'lucide-vue-next';
import {
  AppButton,
  AppDrawer,
  AppEmptyState,
  AppErrorState,
  AppPageHeader,
  AppPagination,
  AppSkeleton,
  AppTabs,
  StatusBadge,
} from '@/components/ui';
import { VenueMediaFrame } from '@/components/v2';
import { BOOKING_FILTER_TABS, useMyBookings } from '@/composables/useMyBookings';
import { BOOKING_STATUS_SPEC } from '@/domain/statusRegistry';
import { formatUtcDateTimeInZone, formatUtcSlotInVenueZone } from '@/types/booking';
import { formatCourtDisplayName } from '@/types/court';
import { SPORT_TYPE_LABEL_MAP } from '@/types/venue';
import { formatCountdown, formatCurrency } from '@/utils/formatters';

const {
  loading,
  errorMessage,
  items,
  page,
  pageSize,
  total,
  statusFilter,
  drawerOpen,
  loadingDetail,
  detailError,
  currentDetail,
  getRemainingMs,
  fetchBookings,
  handleSelectStatus,
  handlePaginationChange,
  openBookingDetail,
  retryBookingDetail,
  goToOrder,
  goToVenue,
  goToVenues,
} = useMyBookings();
</script>

<template>
  <div class="space-y-6">
    <AppPageHeader
      title="我的预约"
      subtitle="查看个人场馆预约进度、待支付倒计时与逐小时时段明细"
      size="lg"
    >
      <template #actions>
        <router-link
          to="/orders"
          class="inline-flex h-10 items-center gap-1.5 rounded-control border border-border-default bg-surface px-3.5 text-[13px] font-medium text-ink-secondary hover:bg-surface-hover hover:text-ink transition-colors"
        >
          <ReceiptText class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
          <span>我的订单</span>
        </router-link>
        <AppButton variant="secondary" :loading="loading" @click="fetchBookings">
          <template #icon>
            <RefreshCw class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
          </template>
          刷新
        </AppButton>
        <AppButton variant="primary" @click="goToVenues">
          <template #icon>
            <Calendar class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
          </template>
          去预约场馆
        </AppButton>
      </template>
    </AppPageHeader>

    <!-- Status Filter Bar -->
    <section
      class="flex items-center justify-between gap-4 rounded-card border border-border-subtle bg-surface px-5 py-3.5"
      aria-label="预约状态筛选"
    >
      <AppTabs
        :model-value="statusFilter"
        :items="BOOKING_FILTER_TABS"
        variant="pill"
        @change="handleSelectStatus"
      />
      <span class="text-xs text-ink-muted shrink-0 num-tabular">
        共 {{ total }} 条记录
      </span>
    </section>

    <!-- Loading Skeleton -->
    <div v-if="loading" class="space-y-3">
      <div
        v-for="idx in 4"
        :key="idx"
        class="flex items-center gap-5 rounded-card border border-border-subtle bg-surface p-5"
      >
        <AppSkeleton width="112px" height="84px" rounded="md" />
        <div class="flex-1 space-y-2.5">
          <AppSkeleton width="180px" height="20px" />
          <AppSkeleton width="280px" height="18px" />
          <AppSkeleton width="220px" height="14px" />
        </div>
        <AppSkeleton width="120px" height="36px" />
      </div>
    </div>

    <!-- Error State -->
    <AppErrorState
      v-else-if="errorMessage"
      variant="card"
      title="加载预约记录失败"
      :description="errorMessage"
      retry-text="重新加载"
      @retry="fetchBookings"
    />

    <!-- Empty State -->
    <AppEmptyState
      v-else-if="items.length === 0"
      :title="statusFilter ? '当前筛选状态下暂无预约记录' : '您还没有预约记录'"
      :description="
        statusFilter
          ? '切换到“全部预约”可查看其他状态的场次，或直接挑选新场馆预约。'
          : '浏览城市运动场馆，实时查看空闲整点时段并在线锁场。'
      "
    >
      <template #actions>
        <AppButton v-if="statusFilter" variant="secondary" @click="handleSelectStatus('')">
          查看全部预约
        </AppButton>
        <AppButton variant="primary" @click="goToVenues">浏览场馆并预约</AppButton>
      </template>
    </AppEmptyState>

    <!-- Booking Ledger List -->
    <div v-else class="space-y-3">
      <article
        v-for="row in items"
        :key="row.bookingId"
        class="flex items-center gap-5 rounded-card border border-border-subtle bg-surface p-5 transition-colors duration-120 hover:border-border-strong"
      >
        <button
          type="button"
          class="w-[116px] shrink-0 rounded-control focus-visible:outline-offset-2"
          @click="goToVenue(row.venueId)"
        >
          <VenueMediaFrame
            :venue-id="row.venueId"
            :sport-type="row.sportTypeSnapshot"
            :alt="row.venueNameSnapshot"
            aspect="4/3"
            rounded="control"
          />
        </button>

        <div class="min-w-0 flex-1 space-y-2">
          <div class="flex items-center gap-2">
            <span class="inline-flex h-[22px] items-center rounded-badge border border-border-subtle bg-surface-subtle px-2 text-xs font-medium text-ink-secondary">
              {{ SPORT_TYPE_LABEL_MAP[row.sportTypeSnapshot] ?? row.sportTypeSnapshot }}
            </span>
            <StatusBadge :spec="BOOKING_STATUS_SPEC[row.bookingStatus]" />
            <span
              v-if="row.bookingStatus === 'PENDING_PAYMENT' && getRemainingMs(row.holdExpiresAt) > 0"
              class="inline-flex items-center gap-1 rounded-badge border border-status-warning-border bg-status-warning-bg px-2 py-0.5 text-xs font-medium text-status-warning-text num-tabular"
            >
              <Clock class="h-3 w-3" :stroke-width="1.75" aria-hidden="true" />
              <span>剩余 {{ formatCountdown(getRemainingMs(row.holdExpiresAt)) }}</span>
            </span>
          </div>

          <div class="flex items-baseline gap-3 min-w-0">
            <button
              type="button"
              class="text-base font-semibold text-ink hover:text-brand truncate text-left transition-colors"
              :title="row.venueNameSnapshot"
              @click="goToVenue(row.venueId)"
            >
              {{ row.venueNameSnapshot }}
            </button>
          </div>

          <div class="flex items-center gap-4 text-[13px] text-ink-secondary">
            <span>{{ formatCourtDisplayName(row.sportTypeSnapshot, row.courtCodeSnapshot) }}</span>
            <span class="text-border-strong">|</span>
            <span class="num-tabular">{{ row.businessDate }}</span>
            <span class="text-border-strong">|</span>
            <span class="num-tabular">共 {{ row.slotCount }} 小时</span>
          </div>

          <div class="text-xs text-ink-muted num-tabular">
            <template v-if="row.bookingStatus === 'PENDING_PAYMENT'">
              支付截止：{{ formatUtcDateTimeInZone(row.holdExpiresAt, row.venueZoneId) }}
            </template>
            <template v-else>
              预订时间：{{ formatUtcDateTimeInZone(row.createdAt, row.venueZoneId) }}
            </template>
          </div>
        </div>

        <!-- Right: Tabular Amount & Actions -->
        <div class="flex shrink-0 flex-col items-end gap-3 pl-4 border-l border-border-subtle min-w-[210px]">
          <div class="text-right">
            <div class="text-[11px] text-ink-muted">报价总额</div>
            <div class="text-xl font-semibold text-ink num-tabular">
              {{ formatCurrency(row.quotedTotalAmount) }}
            </div>
          </div>

          <div class="flex items-center gap-2">
            <AppButton variant="secondary" size="sm" @click="openBookingDetail(row.bookingId)">
              预约明细
            </AppButton>
            <AppButton
              v-if="row.orderId"
              :variant="row.bookingStatus === 'PENDING_PAYMENT' ? 'primary' : 'secondary'"
              size="sm"
              @click="goToOrder(row.orderId)"
            >
              {{ row.bookingStatus === 'PENDING_PAYMENT' ? '立即支付' : '查看订单' }}
            </AppButton>
          </div>
        </div>
      </article>
    </div>

    <!-- Pagination -->
    <div
      v-if="total > 0 && !errorMessage"
      class="rounded-card border border-border-subtle bg-surface px-5 py-3"
    >
      <AppPagination
        :page="page"
        :page-size="pageSize"
        :total="total"
        :page-size-options="[12, 24, 48]"
        @change="handlePaginationChange"
      />
    </div>

    <!-- Right Booking Detail Drawer -->
    <AppDrawer
      v-model:open="drawerOpen"
      title="预约明细"
      subtitle="查看逐小时锁定场地时段与关联订单状态"
      size="md"
    >
      <div v-if="loadingDetail" class="space-y-4">
        <AppSkeleton height="96px" rounded="lg" />
        <AppSkeleton height="160px" rounded="lg" />
        <AppSkeleton height="120px" rounded="lg" />
      </div>

      <AppErrorState
        v-else-if="detailError"
        variant="inline"
        title="加载预约明细失败"
        :description="detailError"
        @retry="retryBookingDetail"
      />

      <div v-else-if="currentDetail" class="space-y-5">
        <!-- Summary Box -->
        <div class="rounded-card border border-border-subtle bg-surface-subtle p-4 space-y-2.5">
          <div class="flex items-center justify-between gap-3">
            <StatusBadge :spec="BOOKING_STATUS_SPEC[currentDetail.bookingStatus]" />
            <span class="text-xl font-semibold text-ink num-tabular">
              {{ formatCurrency(currentDetail.quotedTotalAmount) }}
            </span>
          </div>
          <button
            type="button"
            class="inline-flex items-center gap-1 text-base font-semibold text-ink hover:text-brand text-left transition-colors"
            @click="goToVenue(currentDetail.venueId)"
          >
            <span>{{ currentDetail.venueNameSnapshot }}</span>
            <ChevronRight class="h-4 w-4 shrink-0" :stroke-width="1.5" aria-hidden="true" />
          </button>
          <div class="text-xs text-ink-secondary">
            {{ formatCourtDisplayName(currentDetail.sportTypeSnapshot, currentDetail.courtCodeSnapshot) }}
            · {{ SPORT_TYPE_LABEL_MAP[currentDetail.sportTypeSnapshot] ?? currentDetail.sportTypeSnapshot }}
          </div>
        </div>

        <!-- Metadata Key-Values -->
        <dl class="divide-y divide-border-subtle rounded-card border border-border-subtle bg-surface px-4">
          <div class="flex items-center justify-between py-3 text-xs">
            <dt class="text-ink-muted">预约日期</dt>
            <dd class="font-medium text-ink num-tabular">{{ currentDetail.businessDate }}</dd>
          </div>
          <div class="flex items-center justify-between py-3 text-xs">
            <dt class="text-ink-muted">预约时长</dt>
            <dd class="font-medium text-ink num-tabular">共 {{ currentDetail.slotCount }} 小时</dd>
          </div>
          <div v-if="currentDetail.bookingStatus === 'PENDING_PAYMENT'" class="flex items-center justify-between py-3 text-xs">
            <dt class="text-ink-muted">支付截止时间</dt>
            <dd class="font-medium text-status-warning-text num-tabular">
              {{ formatUtcDateTimeInZone(currentDetail.holdExpiresAt, currentDetail.venueZoneId) }}
            </dd>
          </div>
          <div v-if="currentDetail.cancelDeadlineAt" class="flex items-center justify-between py-3 text-xs">
            <dt class="text-ink-muted">免费取消截止</dt>
            <dd class="font-medium text-ink num-tabular">
              {{ formatUtcDateTimeInZone(currentDetail.cancelDeadlineAt, currentDetail.venueZoneId) }}
            </dd>
          </div>
          <div class="flex items-center justify-between py-3 text-xs">
            <dt class="text-ink-muted">下单时间</dt>
            <dd class="text-ink-secondary num-tabular">
              {{ formatUtcDateTimeInZone(currentDetail.createdAt, currentDetail.venueZoneId) }}
            </dd>
          </div>
          <div class="flex items-center justify-between py-3 text-xs">
            <dt class="text-ink-muted">营业时区</dt>
            <dd class="font-mono-code text-ink-secondary">{{ currentDetail.venueZoneId }}</dd>
          </div>
        </dl>

        <!-- Slot Breakdown -->
        <div class="space-y-2.5">
          <h4 class="text-sm font-semibold text-ink">逐片时段与报价明细</h4>
          <div class="divide-y divide-border-subtle rounded-card border border-border-subtle bg-surface">
            <div
              v-for="slot in currentDetail.slots"
              :key="slot.bookingSlotId"
              class="flex items-center justify-between px-4 py-3 text-[13px]"
            >
              <span class="font-medium text-ink num-tabular">
                {{ formatUtcSlotInVenueZone(slot.slotStartAtUtc, slot.slotEndAtUtc, currentDetail.venueZoneId) }}
              </span>
              <span class="font-semibold text-ink num-tabular">
                {{ formatCurrency(slot.unitAmount) }}
              </span>
            </div>
          </div>
        </div>
      </div>

      <template #footer>
        <div v-if="currentDetail" class="flex items-center justify-end gap-3">
          <AppButton variant="secondary" @click="goToVenue(currentDetail.venueId)">
            查看场馆
          </AppButton>
          <AppButton
            v-if="currentDetail.orderId"
            variant="primary"
            @click="goToOrder(currentDetail.orderId)"
          >
            {{ currentDetail.bookingStatus === 'PENDING_PAYMENT' ? '立即去支付' : '查看订单详情' }}
          </AppButton>
        </div>
      </template>
    </AppDrawer>
  </div>
</template>

<script setup lang="ts">
import { Calendar, Clock, RefreshCw } from 'lucide-vue-next';
import {
  AppButton,
  AppEmptyState,
  AppErrorState,
  AppPageHeader,
  AppPagination,
  AppSkeleton,
  AppTabs,
  StatusBadge,
} from '@/components/ui';
import { VenueMediaFrame } from '@/components/v2';
import { ORDER_FILTER_TABS, useMyOrders } from '@/composables/useMyOrders';
import { resolveOrderCompositeStatusSpec } from '@/domain/statusRegistry';
import { formatUtcDateTimeInZone } from '@/types/booking';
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
  getRemainingMs,
  fetchOrders,
  handleSelectStatus,
  handlePaginationChange,
  goToOrderDetail,
  goToVenue,
  goToVenues,
} = useMyOrders();
</script>

<template>
  <div class="space-y-6">
    <AppPageHeader
      title="我的订单"
      subtitle="查看个人场馆订单账单、支付倒计时与原路全额退款状态"
      size="lg"
    >
      <template #actions>
        <router-link
          to="/bookings"
          class="inline-flex h-10 items-center gap-1.5 rounded-control border border-border-default bg-surface px-3.5 text-[13px] font-medium text-ink-secondary hover:bg-surface-hover hover:text-ink transition-colors"
        >
          <Calendar class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
          <span>我的预约</span>
        </router-link>
        <AppButton variant="secondary" :loading="loading" @click="fetchOrders">
          <template #icon>
            <RefreshCw class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
          </template>
          刷新
        </AppButton>
        <AppButton variant="primary" @click="goToVenues">
          去预约场馆
        </AppButton>
      </template>
    </AppPageHeader>

    <!-- Status Filter Bar -->
    <section
      class="flex items-center justify-between gap-4 rounded-card border border-border-subtle bg-surface px-5 py-3.5"
      aria-label="订单状态筛选"
    >
      <AppTabs
        :model-value="statusFilter"
        :items="ORDER_FILTER_TABS"
        variant="pill"
        @change="handleSelectStatus"
      />
      <span class="text-xs text-ink-muted shrink-0 num-tabular">
        共 {{ total }} 笔订单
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
          <AppSkeleton width="260px" height="14px" />
        </div>
        <AppSkeleton width="120px" height="36px" />
      </div>
    </div>

    <!-- Error State -->
    <AppErrorState
      v-else-if="errorMessage"
      variant="card"
      title="加载订单列表失败"
      :description="errorMessage"
      retry-text="重新加载"
      @retry="fetchOrders"
    />

    <!-- Empty State -->
    <AppEmptyState
      v-else-if="items.length === 0"
      :title="statusFilter ? '当前筛选状态下暂无订单' : '您还没有消费订单'"
      :description="
        statusFilter
          ? '切换到“全部订单”可查看其他状态的账单记录。'
          : '完成场馆选场锁定后，订单会实时同步并展示在此处。'
      "
    >
      <template #actions>
        <AppButton v-if="statusFilter" variant="secondary" @click="handleSelectStatus('')">
          查看全部订单
        </AppButton>
        <AppButton variant="primary" @click="goToVenues">浏览场馆并预约</AppButton>
      </template>
    </AppEmptyState>

    <!-- Order Ledger List -->
    <div v-else class="space-y-3">
      <article
        v-for="row in items"
        :key="row.orderId"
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
            <StatusBadge
              :spec="resolveOrderCompositeStatusSpec(row.orderStatus, row.closeReason, row.refundStatus)"
            />
            <span
              v-if="row.orderStatus === 'PENDING_PAYMENT' && getRemainingMs(row.paymentDeadline) > 0"
              class="inline-flex items-center gap-1 rounded-badge border border-status-warning-border bg-status-warning-bg px-2 py-0.5 text-xs font-medium text-status-warning-text num-tabular"
            >
              <Clock class="h-3 w-3" :stroke-width="1.75" aria-hidden="true" />
              <span>剩余 {{ formatCountdown(getRemainingMs(row.paymentDeadline)) }}</span>
            </span>
          </div>

          <button
            type="button"
            class="block text-base font-semibold text-ink hover:text-brand truncate text-left transition-colors"
            :title="row.venueNameSnapshot"
            @click="goToVenue(row.venueId)"
          >
            {{ row.venueNameSnapshot }}
          </button>

          <div class="flex items-center gap-4 text-[13px] text-ink-secondary">
            <span>{{ formatCourtDisplayName(row.sportTypeSnapshot, row.courtCodeSnapshot) }}</span>
            <span class="text-border-strong">|</span>
            <span class="num-tabular">{{ row.businessDate }}</span>
            <span class="text-border-strong">|</span>
            <span class="num-tabular">共 {{ row.slotCount }} 小时</span>
          </div>

          <div class="flex items-center gap-4 text-xs text-ink-muted">
            <span class="font-mono-code">订单号 {{ row.orderNo }}</span>
            <span class="text-border-strong">|</span>
            <span class="num-tabular">
              <template v-if="row.orderStatus === 'PENDING_PAYMENT'">
                支付截止：{{ formatUtcDateTimeInZone(row.paymentDeadline, row.venueZoneId) }}
              </template>
              <template v-else>
                下单时间：{{ formatUtcDateTimeInZone(row.createdAt, row.venueZoneId) }}
              </template>
            </span>
          </div>
        </div>

        <!-- Right: Tabular Amount & Primary CTA -->
        <div class="flex shrink-0 flex-col items-end gap-3 pl-4 border-l border-border-subtle min-w-[180px]">
          <div class="text-right">
            <div class="text-[11px] text-ink-muted">
              {{ row.orderStatus === 'PAID' ? '实付总额' : '订单金额' }}
            </div>
            <div class="text-xl font-semibold text-ink num-tabular">
              {{ formatCurrency(row.totalAmount) }}
            </div>
          </div>

          <AppButton
            :variant="row.orderStatus === 'PENDING_PAYMENT' ? 'primary' : 'secondary'"
            size="sm"
            @click="goToOrderDetail(row.orderId)"
          >
            {{ row.orderStatus === 'PENDING_PAYMENT' ? '立即支付' : '查看详情' }}
          </AppButton>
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
  </div>
</template>

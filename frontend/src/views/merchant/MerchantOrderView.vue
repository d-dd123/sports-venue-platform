<script setup lang="ts">
import { Eye, RefreshCw } from 'lucide-vue-next';
import {
  AppButton,
  AppDataTable,
  AppDatePicker,
  AppFilterBar,
  AppPageHeader,
  AppSelect,
  StatusBadge,
  type DataTableColumn,
} from '@/components/ui';
import { OrderReadonlyDrawerV2 } from '@/components/v2';
import {
  MERCHANT_ORDER_STATUS_OPTIONS,
  useMerchantOrders,
} from '@/composables/useMerchantOrders';
import {
  ORDER_CLOSE_REASON_TEXT,
  resolveOrderCompositeStatusSpec,
} from '@/domain/statusRegistry';
import { formatUtcDateTimeInZone } from '@/types/booking';
import { formatCourtDisplayName } from '@/types/court';
import type { OrderSummary } from '@/types/order';
import { SPORT_TYPE_LABEL_MAP } from '@/types/venue';
import { formatCurrency } from '@/utils/formatters';

const {
  loading,
  errorMessage,
  items,
  page,
  pageSize,
  total,
  venueOptions,
  filters,
  todayStr,
  tomorrowStr,
  hasActiveFilters,
  drawerOpen,
  loadingDetail,
  detailError,
  currentDetail,
  fetchOrders,
  handleSearch,
  handleReset,
  setQuickDate,
  handlePageChange,
  openDetail,
  retryDetail,
} = useMerchantOrders();

const columns: DataTableColumn[] = [
  { key: 'orderNo', label: '订单编号 / 下单用户', minWidth: '220px', fixed: 'left' },
  { key: 'venue', label: '场馆与场地', minWidth: '240px' },
  { key: 'schedule', label: '预约日期与时长', width: '165px', numeric: true },
  { key: 'totalAmount', label: '订单总额', width: '125px', align: 'right', numeric: true },
  { key: 'status', label: '订单与退款状态', width: '165px' },
  { key: 'createdAt', label: '创建时间', minWidth: '175px', numeric: true },
  { key: 'actions', label: '操作', width: '104px', fixed: 'right', align: 'right' },
];
</script>

<template>
  <div class="space-y-5">
    <AppPageHeader
      title="商家订单"
      subtitle="按场馆、状态与预约日期检索归属本商家的全部实时与历史预约账目（只读查阅）"
    >
      <template #badge>
        <StatusBadge label="只读账目" tone="neutral" :show-dot="false" compact />
      </template>
      <template #actions>
        <AppButton variant="secondary" size="md" :loading="loading" @click="fetchOrders">
          <template #icon>
            <RefreshCw class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
          </template>
          刷新
        </AppButton>
      </template>
    </AppPageHeader>

    <!-- Compact Multi-Filter Bar with Merchant Venue Dropdown & Date Quick Switch -->
    <AppFilterBar
      :loading="loading"
      :show-reset="hasActiveFilters"
      @search="handleSearch"
      @reset="handleReset"
    >
      <div class="w-[240px]">
        <AppSelect
          :model-value="filters.venueId"
          :options="venueOptions"
          placeholder="选择归属场馆"
          size="sm"
          searchable
          clearable
          @update:model-value="(v) => { filters.venueId = String(v || ''); handleSearch(); }"
        />
      </div>

      <div class="w-[156px]">
        <AppSelect
          :model-value="filters.status"
          :options="MERCHANT_ORDER_STATUS_OPTIONS"
          placeholder="订单状态"
          size="sm"
          clearable
          @update:model-value="(v) => { filters.status = (v || '') as typeof filters.status; handleSearch(); }"
        />
      </div>

      <!-- Quick Date Presets -->
      <div
        class="inline-flex h-7 items-center rounded-control border border-border-default bg-surface-subtle p-0.5 text-xs"
        role="group"
        aria-label="快捷预约日期"
      >
        <button
          type="button"
          :class="[
            'h-6 rounded-[4px] px-2.5 font-medium transition-colors',
            filters.businessDate === ''
              ? 'bg-surface text-ink font-semibold'
              : 'text-ink-secondary hover:text-ink',
          ]"
          @click="setQuickDate('')"
        >
          全部日期
        </button>
        <button
          type="button"
          :class="[
            'h-6 rounded-[4px] px-2.5 font-medium transition-colors',
            filters.businessDate === todayStr
              ? 'bg-surface text-ink font-semibold'
              : 'text-ink-secondary hover:text-ink',
          ]"
          @click="setQuickDate(todayStr)"
        >
          今日
        </button>
        <button
          type="button"
          :class="[
            'h-6 rounded-[4px] px-2.5 font-medium transition-colors',
            filters.businessDate === tomorrowStr
              ? 'bg-surface text-ink font-semibold'
              : 'text-ink-secondary hover:text-ink',
          ]"
          @click="setQuickDate(tomorrowStr)"
        >
          明日
        </button>
      </div>

      <div class="w-[160px]">
        <AppDatePicker
          :model-value="filters.businessDate"
          mode="date"
          size="sm"
          placeholder="指定预约日期"
          clearable
          @update:model-value="(v) => { filters.businessDate = typeof v === 'string' ? v : ''; handleSearch(); }"
        />
      </div>
    </AppFilterBar>

    <!-- High-Density Readonly Orders DataTable -->
    <AppDataTable
      :columns="columns"
      :rows="items"
      row-key="orderId"
      :loading="loading"
      :error="errorMessage"
      error-title="加载商家订单失败"
      :empty-title="hasActiveFilters ? '无符合筛选条件的订单' : '暂无商家订单记录'"
      :empty-description="
        hasActiveFilters
          ? '尝试清空场馆、状态或预约日期条件查看全部归属订单。'
          : '用户预约并生成本商家场馆订单后，会实时同步展示在此列表。'
      "
      min-table-width="1100px"
      :page="page"
      :page-size="pageSize"
      :total="total"
      :page-size-options="[10, 20, 50]"
      @retry="fetchOrders"
      @page-change="handlePageChange"
    >
      <template #cell-orderNo="{ row }">
        <div class="space-y-0.5">
          <div class="font-mono-code text-xs font-semibold text-ink">
            {{ (row as OrderSummary).orderNo }}
          </div>
          <div class="text-xs text-ink-muted truncate max-w-[200px]">
            用户：{{ (row as OrderSummary).userNickname || '运动会员' }}
          </div>
        </div>
      </template>

      <template #cell-venue="{ row }">
        <div class="space-y-1">
          <div
            class="text-[13px] font-medium text-ink truncate max-w-[240px]"
            :title="(row as OrderSummary).venueNameSnapshot"
          >
            {{ (row as OrderSummary).venueNameSnapshot }}
          </div>
          <div class="flex items-center gap-1.5 text-xs text-ink-secondary">
            <span class="rounded-badge border border-border-subtle bg-surface-subtle px-1.5 py-0.5 text-[11px] font-medium text-ink-secondary">
              {{
                SPORT_TYPE_LABEL_MAP[(row as OrderSummary).sportTypeSnapshot] ??
                (row as OrderSummary).sportTypeSnapshot
              }}
            </span>
            <span>
              {{
                formatCourtDisplayName(
                  (row as OrderSummary).sportTypeSnapshot,
                  (row as OrderSummary).courtCodeSnapshot,
                )
              }}
            </span>
          </div>
        </div>
      </template>

      <template #cell-schedule="{ row }">
        <div class="space-y-0.5">
          <div class="text-[13px] font-medium text-ink num-tabular">
            {{ (row as OrderSummary).businessDate }}
          </div>
          <div class="text-xs text-ink-muted num-tabular">
            共 {{ (row as OrderSummary).slotCount }} 小时 · 详看抽屉
          </div>
        </div>
      </template>

      <template #cell-totalAmount="{ row }">
        <span class="text-[13px] font-semibold text-ink num-tabular">
          {{ formatCurrency((row as OrderSummary).totalAmount) }}
        </span>
      </template>

      <template #cell-status="{ row }">
        <div class="space-y-1">
          <StatusBadge
            :spec="
              resolveOrderCompositeStatusSpec(
                (row as OrderSummary).orderStatus,
                (row as OrderSummary).closeReason,
                (row as OrderSummary).refundStatus,
              )
            "
            compact
          />
          <div
            v-if="(row as OrderSummary).closeReason"
            class="text-[11px] text-ink-muted truncate max-w-[150px]"
          >
            {{
              ORDER_CLOSE_REASON_TEXT[(row as OrderSummary).closeReason!] ??
              (row as OrderSummary).closeReason
            }}
          </div>
        </div>
      </template>

      <template #cell-createdAt="{ row }">
        <span class="text-xs text-ink-secondary num-tabular">
          {{
            formatUtcDateTimeInZone(
              (row as OrderSummary).createdAt,
              (row as OrderSummary).venueZoneId,
            )
          }}
        </span>
      </template>

      <template #cell-actions="{ row }">
        <AppButton
          size="sm"
          variant="ghost"
          @click="openDetail((row as OrderSummary).orderId)"
        >
          <template #icon>
            <Eye class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
          </template>
          详情
        </AppButton>
      </template>

      <template v-if="hasActiveFilters" #empty>
        <AppButton size="sm" variant="secondary" @click="handleReset">清空筛选条件</AppButton>
      </template>
    </AppDataTable>

    <!-- Readonly Order Detail Drawer (strictly showUserId = false) -->
    <OrderReadonlyDrawerV2
      v-model:open="drawerOpen"
      :loading="loadingDetail"
      :error="detailError"
      :detail="currentDetail"
      title="商家订单详情（只读）"
      :show-user-id="false"
      @retry="retryDetail"
    />
  </div>
</template>

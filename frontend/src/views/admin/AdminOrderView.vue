<script setup lang="ts">
import { Eye, ReceiptText, RefreshCw, Search } from 'lucide-vue-next';
import {
  AppButton,
  AppDataTable,
  AppDatePicker,
  AppEmptyState,
  AppFilterBar,
  AppInput,
  AppPageHeader,
  AppSelect,
  StatusBadge,
  type DataTableColumn,
} from '@/components/ui';
import { OrderReadonlyDrawerV2 } from '@/components/v2';
import { ADMIN_ORDER_STATUS_OPTIONS, useAdminOrders } from '@/composables/useAdminOrders';
import {
  ORDER_CLOSE_REASON_TEXT,
  resolveOrderCompositeStatusSpec,
} from '@/domain/statusRegistry';
import { formatUtcDateTimeInZone } from '@/types/booking';
import { formatCourtDisplayName } from '@/types/court';
import type { OrderStatus, OrderSummary } from '@/types/order';
import { SPORT_TYPE_LABEL_MAP } from '@/types/venue';
import { formatCurrency } from '@/utils/formatters';

const {
  loading,
  loadError,
  items,
  page,
  pageSize,
  total,
  filters,
  advancedFilterCount,
  hasActiveFilters,
  drawerOpen,
  loadingDetail,
  detailError,
  currentDetail,
  fetchOrders,
  handleSearch,
  handleReset,
  handlePageChange,
  openDetail,
  retryDetail,
} = useAdminOrders();

const columns: DataTableColumn[] = [
  { key: 'orderNo', label: '订单编号 / ID', width: '188px', fixed: 'left', numeric: true },
  { key: 'subjects', label: '下单用户与归属商家', width: '192px' },
  { key: 'venue', label: '场馆与场地', width: '198px' },
  { key: 'schedule', label: '预约日期 / 时长', width: '118px', numeric: true },
  { key: 'totalAmount', label: '订单总额', width: '104px', align: 'right', numeric: true },
  { key: 'status', label: '订单与退款状态', width: '142px' },
  { key: 'createdAt', label: '创建时间', width: '148px', numeric: true },
  { key: 'actions', label: '操作', width: '88px', fixed: 'right', align: 'right' },
];
</script>

<template>
  <div class="space-y-4">
    <AppPageHeader
      title="全平台订单监控"
      subtitle="跨商家只读检索全平台预约订单、逐片价格快照、支付尝试与退款流水记录"
    >
      <template #badge>
        <StatusBadge :label="`共 ${total} 笔订单`" tone="neutral" :show-dot="false" compact />
      </template>
      <template #actions>
        <AppButton variant="secondary" size="sm" :loading="loading" @click="fetchOrders">
          <template #icon>
            <RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
          </template>
          刷新
        </AppButton>
      </template>
    </AppPageHeader>

    <!-- Compact Multi-Filter Bar with Collapsible Exact-ID Advanced Filters -->
    <AppFilterBar
      :loading="loading"
      :show-reset="hasActiveFilters"
      :advanced-count="advancedFilterCount"
      @search="handleSearch"
      @reset="handleReset"
    >
      <div class="w-[228px]">
        <AppInput
          v-model="filters.orderNo"
          placeholder="订单编号（支持模糊检索）"
          size="sm"
          clearable
          @enter="handleSearch"
        >
          <template #prefix>
            <Search class="h-3.5 w-3.5 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
          </template>
        </AppInput>
      </div>

      <div class="w-[144px]">
        <AppSelect
          :model-value="filters.status"
          :options="ADMIN_ORDER_STATUS_OPTIONS"
          placeholder="订单状态"
          size="sm"
          @update:model-value="(val) => { filters.status = (val as OrderStatus | '') || ''; handleSearch(); }"
        />
      </div>

      <div class="w-[168px]">
        <AppDatePicker
          :model-value="filters.businessDate"
          placeholder="预约日期"
          size="sm"
          clearable
          @update:model-value="(val) => { filters.businessDate = String(val || ''); handleSearch(); }"
        />
      </div>

      <template #advanced>
        <div class="w-[200px]">
          <AppInput
            v-model="filters.userId"
            placeholder="精确用户 ID"
            size="sm"
            numeric
            clearable
            @enter="handleSearch"
          />
        </div>
        <div class="w-[200px]">
          <AppInput
            v-model="filters.merchantId"
            placeholder="精确商家 ID"
            size="sm"
            numeric
            clearable
            @enter="handleSearch"
          />
        </div>
        <div class="w-[200px]">
          <AppInput
            v-model="filters.venueId"
            placeholder="精确场馆 ID"
            size="sm"
            numeric
            clearable
            @enter="handleSearch"
          />
        </div>
      </template>
    </AppFilterBar>

    <!-- Wide Sticky-Column Order Table -->
    <section class="rounded-card border border-border-subtle bg-surface overflow-hidden">
      <AppDataTable
        :columns="columns"
        :rows="items"
        :loading="loading"
        :error="loadError"
        row-key="orderId"
        min-table-width="1178px"
        :page="page"
        :page-size="pageSize"
        :total="total"
        :page-size-options="[10, 20, 50]"
        @retry="fetchOrders"
        @page-change="handlePageChange"
      >
        <template #cell-orderNo="{ row }">
          <div class="space-y-0.5">
            <div class="font-semibold text-ink font-mono-code text-xs">
              {{ (row as OrderSummary).orderNo }}
            </div>
            <div class="text-[11px] text-ink-muted font-mono-code">
              ID {{ (row as OrderSummary).orderId }}
            </div>
          </div>
        </template>

        <template #cell-subjects="{ row }">
          <div class="space-y-0.5 text-xs max-w-[180px]">
            <div class="text-ink truncate" :title="`${(row as OrderSummary).userNickname || '未设置昵称'} (${(row as OrderSummary).userId})`">
              <span class="font-medium">{{ (row as OrderSummary).userNickname || '未设置昵称' }}</span>
              <span class="ml-1 font-mono-code text-[11px] text-ink-muted">
                ({{ (row as OrderSummary).userId }})
              </span>
            </div>
            <div class="text-[11px] text-ink-muted font-mono-code truncate">
              商家 {{ (row as OrderSummary).merchantIdSnapshot }}
            </div>
          </div>
        </template>

        <template #cell-venue="{ row }">
          <div class="space-y-1 max-w-[186px]">
            <div class="font-medium text-ink truncate" :title="(row as OrderSummary).venueNameSnapshot">
              {{ (row as OrderSummary).venueNameSnapshot }}
            </div>
            <div class="flex items-center gap-1.5 text-xs text-ink-secondary">
              <span
                class="rounded-badge border border-border-subtle bg-surface-subtle px-1.5 py-0.5 text-[10px] font-medium"
              >
                {{
                  SPORT_TYPE_LABEL_MAP[(row as OrderSummary).sportTypeSnapshot] ??
                  (row as OrderSummary).sportTypeSnapshot
                }}
              </span>
              <span class="truncate">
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
            <div class="font-medium text-ink num-tabular">
              {{ (row as OrderSummary).businessDate }}
            </div>
            <div class="text-[11px] text-ink-muted num-tabular">
              共 {{ (row as OrderSummary).slotCount }} 小时
            </div>
          </div>
        </template>

        <template #cell-totalAmount="{ row }">
          <span class="font-semibold text-ink num-tabular">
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
              class="text-[11px] text-ink-muted"
            >
              {{ ORDER_CLOSE_REASON_TEXT[(row as OrderSummary).closeReason!] }}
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
            variant="ghost"
            size="sm"
            @click="openDetail((row as OrderSummary).orderId)"
          >
            <template #icon>
              <Eye class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
            </template>
            详情
          </AppButton>
        </template>

        <template #empty>
          <AppEmptyState
            title="暂无符合条件的平台订单"
            description="可调整订单编号、状态、预约日期或展开高级筛选重置精确 ID 条件。"
            compact
          >
            <template #icon>
              <ReceiptText class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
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

    <!-- Readonly Order Detail Drawer (with userId visible for Platform Admin) -->
    <OrderReadonlyDrawerV2
      v-model:open="drawerOpen"
      :loading="loadingDetail"
      :error="detailError"
      :detail="currentDetail"
      title="平台订单详情（只读）"
      :show-user-id="true"
      @retry="retryDetail"
    />
  </div>
</template>

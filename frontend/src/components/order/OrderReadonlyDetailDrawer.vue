<script setup lang="ts">
import { computed } from 'vue';
import { formatUtcDateTimeInZone, formatUtcSlotInVenueZone } from '@/types/booking';
import { formatCourtDisplayName } from '@/types/court';
import {
  ORDER_CLOSE_REASON_LABEL,
  ORDER_STATUS_META,
  PAYMENT_STATUS_META,
  type OrderDetail,
} from '@/types/order';
import { SPORT_TYPE_LABEL_MAP } from '@/types/venue';
import { formatConsumerPrice } from '@/utils/venueBookingView';

const props = withDefaults(
  defineProps<{
    visible: boolean;
    loading: boolean;
    detail: OrderDetail | null;
    title?: string;
  }>(),
  {
    title: '订单详情（只读）',
  },
);

const emit = defineEmits<{
  (e: 'update:visible', value: boolean): void;
}>();

const drawerVisible = computed({
  get: () => props.visible,
  set: (value: boolean) => emit('update:visible', value),
});

const closeReasonText = computed(() => {
  if (!props.detail?.closeReason) {
    return '-';
  }
  return ORDER_CLOSE_REASON_LABEL[props.detail.closeReason] ?? props.detail.closeReason;
});
</script>

<template>
  <el-drawer v-model="drawerVisible" :title="title" size="640px">
    <div v-loading="loading" class="readonly-drawer-body">
      <template v-if="detail">
        <div class="drawer-head">
          <div>
            <div class="order-no mono-text">{{ detail.orderNo }}</div>
            <div class="venue-title">
              {{ detail.venueNameSnapshot }} ·
              {{ formatCourtDisplayName(detail.sportTypeSnapshot, detail.courtCodeSnapshot) }}
            </div>
          </div>
          <el-tag :type="ORDER_STATUS_META[detail.orderStatus]?.type ?? 'info'" size="large">
            {{ ORDER_STATUS_META[detail.orderStatus]?.label ?? detail.orderStatus }}
          </el-tag>
        </div>

        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="订单总额">
            <span class="amount-highlight mono-text">
              {{ formatConsumerPrice(detail.totalAmount) }}
            </span>
          </el-descriptions-item>
          <el-descriptions-item label="运动类型">
            {{ SPORT_TYPE_LABEL_MAP[detail.sportTypeSnapshot] ?? detail.sportTypeSnapshot }}
          </el-descriptions-item>
          <el-descriptions-item label="营业日（场馆当地）">
            <span class="mono-text">{{ detail.businessDate }}</span>（{{ detail.venueZoneId }}）
          </el-descriptions-item>
          <el-descriptions-item label="时长">
            共 {{ detail.slotCount }} 小时
          </el-descriptions-item>
          <el-descriptions-item label="订单 ID">
            <span class="mono-text">{{ detail.orderId }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="关联预约 ID">
            <span class="mono-text">{{ detail.bookingId }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="下单用户 ID">
            <span class="mono-text">{{ detail.userId }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="商家归属快照 ID">
            <span class="mono-text">{{ detail.merchantIdSnapshot }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="场馆 ID / 场地 ID">
            <span class="mono-text">{{ detail.venueId }} / {{ detail.courtId }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="关闭原因">
            {{ closeReasonText }}
          </el-descriptions-item>
          <el-descriptions-item label="创建时间">
            <span class="mono-text">{{ formatUtcDateTimeInZone(detail.createdAt, detail.venueZoneId) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="支付截止">
            <span class="mono-text">{{ formatUtcDateTimeInZone(detail.paymentDeadline, detail.venueZoneId) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="支付时间">
            <span class="mono-text">{{ formatUtcDateTimeInZone(detail.paidAt, detail.venueZoneId) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="关闭时间">
            <span class="mono-text">{{ formatUtcDateTimeInZone(detail.closedAt, detail.venueZoneId) }}</span>
          </el-descriptions-item>
        </el-descriptions>

        <div class="section-block">
          <h3 class="section-subtitle">
            不可变逐片价格快照（{{ detail.priceSnapshots.length }} 片）
          </h3>
          <el-table :data="detail.priceSnapshots" border size="small">
            <el-table-column label="场馆当地时段" min-width="150">
              <template #default="{ row }">
                <span class="mono-text">
                  {{ formatUtcSlotInVenueZone(row.slotStartAtUtc, row.slotEndAtUtc, detail.venueZoneId) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="预约片 ID" min-width="160">
              <template #default="{ row }">
                <span class="mono-text">{{ row.bookingSlotId }}</span>
              </template>
            </el-table-column>
            <el-table-column label="成交单价" width="110" align="right">
              <template #default="{ row }">
                <span class="mono-text">{{ formatConsumerPrice(row.unitAmount) }}</span>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <div class="section-block">
          <h3 class="section-subtitle">支付尝试留痕（{{ detail.payments.length }} 条）</h3>
          <el-table :data="detail.payments" border size="small">
            <el-table-column label="状态" width="120">
              <template #default="{ row }">
                <el-tag
                  size="small"
                  :type="PAYMENT_STATUS_META[row.paymentStatus as keyof typeof PAYMENT_STATUS_META]?.type ?? 'info'"
                >
                  {{
                    PAYMENT_STATUS_META[row.paymentStatus as keyof typeof PAYMENT_STATUS_META]?.label ??
                    row.paymentStatus
                  }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="金额" width="110" align="right">
              <template #default="{ row }">
                <span class="mono-text">{{ formatConsumerPrice(row.amount) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="请求时间" min-width="160">
              <template #default="{ row }">
                <span class="mono-text">
                  {{ formatUtcDateTimeInZone(row.requestedAt, detail.venueZoneId) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="失败原因编码" min-width="130">
              <template #default="{ row }">
                <span class="mono-text">{{ row.failureCode || '-' }}</span>
              </template>
            </el-table-column>
            <template #empty>
              <span class="empty-text">暂无支付尝试记录</span>
            </template>
          </el-table>
        </div>
      </template>
    </div>
  </el-drawer>
</template>

<style scoped>
.readonly-drawer-body {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.drawer-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
}

.order-no {
  font-size: 12.5px;
  color: var(--svp-text-muted);
}

.venue-title {
  margin-top: 4px;
  font-size: 16px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.amount-highlight {
  font-weight: 700;
  color: var(--el-color-primary);
}

.section-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.section-subtitle {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.empty-text {
  font-size: 12.5px;
  color: var(--svp-text-muted);
}

.mono-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}
</style>

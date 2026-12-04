<script setup lang="ts">
import { computed } from 'vue';
import { formatUtcDateTimeInZone, formatUtcSlotInVenueZone } from '@/types/booking';
import { formatCourtDisplayName } from '@/types/court';
import {
  getOrderBusinessStatusMeta,
  ORDER_CLOSE_REASON_LABEL,
  PAYMENT_STATUS_META,
  REFUND_CHANNEL_LABEL,
  REFUND_STATUS_META,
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
    showUserId?: boolean;
  }>(),
  {
    title: '订单详情（只读）',
    showUserId: false,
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
          <el-tag
            :type="getOrderBusinessStatusMeta(detail.orderStatus, detail.closeReason, detail.refundStatus).type"
            size="large"
          >
            {{ getOrderBusinessStatusMeta(detail.orderStatus, detail.closeReason, detail.refundStatus).label }}
          </el-tag>
        </div>

        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="下单用户">
            <span>{{ detail.userNickname || `用户 ${detail.userId}` }}</span>
            <span v-if="showUserId" class="mono-text" style="color: var(--svp-text-muted)">
              （ID: {{ detail.userId }}）
            </span>
          </el-descriptions-item>
          <el-descriptions-item label="订单总额">
            <span class="amount-highlight mono-text">
              {{ formatConsumerPrice(detail.totalAmount) }}
            </span>
          </el-descriptions-item>
          <el-descriptions-item label="运动类型">
            {{ SPORT_TYPE_LABEL_MAP[detail.sportTypeSnapshot] ?? detail.sportTypeSnapshot }}
          </el-descriptions-item>
          <el-descriptions-item label="预约日期">
            <span class="mono-text">{{ detail.businessDate }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="时长">
            共 {{ detail.slotCount }} 小时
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
          <el-descriptions-item label="退款状态 / 金额">
            <span v-if="detail.refundStatus === 'REFUNDED'" class="mono-text">
              已全额退款（{{ formatConsumerPrice(detail.refundedAmount ?? detail.totalAmount) }}）
            </span>
            <span v-else-if="detail.refundStatus === 'REFUNDING'">退款处理中</span>
            <span v-else>未退款</span>
          </el-descriptions-item>
          <el-descriptions-item label="退款时间">
            <span class="mono-text">{{ formatUtcDateTimeInZone(detail.refundedAt, detail.venueZoneId) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="关闭时间">
            <span class="mono-text">{{ formatUtcDateTimeInZone(detail.closedAt, detail.venueZoneId) }}</span>
          </el-descriptions-item>
        </el-descriptions>

        <div class="section-block">
          <h3 class="section-subtitle">
            时段费用明细（{{ detail.priceSnapshots.length }} 个时段）
          </h3>
          <el-table :data="detail.priceSnapshots" border size="small">
            <el-table-column label="预约时段" min-width="150">
              <template #default="{ row }">
                <span class="mono-text">
                  {{ formatUtcSlotInVenueZone(row.slotStartAtUtc, row.slotEndAtUtc, detail.venueZoneId) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="明细编号" min-width="160">
              <template #default="{ row }">
                <span class="mono-text">{{ row.bookingSlotId }}</span>
              </template>
            </el-table-column>
            <el-table-column label="单价" width="110" align="right">
              <template #default="{ row }">
                <span class="mono-text">{{ formatConsumerPrice(row.unitAmount) }}</span>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <div class="section-block">
          <h3 class="section-subtitle">支付记录（{{ detail.payments.length }} 条）</h3>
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
            <el-table-column label="结果编码" min-width="130">
              <template #default="{ row }">
                <span class="mono-text">{{ row.failureCode || '-' }}</span>
              </template>
            </el-table-column>
            <template #empty>
              <span class="empty-text">暂无支付记录</span>
            </template>
          </el-table>
        </div>

        <div v-if="(detail.refunds?.length ?? 0) > 0" class="section-block">
          <h3 class="section-subtitle">退款记录（{{ detail.refunds?.length ?? 0 }} 条）</h3>
          <el-table :data="detail.refunds" border size="small">
            <el-table-column label="退款单号" min-width="160">
              <template #default="{ row }">
                <span class="mono-text">{{ row.refundNo }}</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="105">
              <template #default="{ row }">
                <el-tag
                  size="small"
                  :type="REFUND_STATUS_META[row.refundStatus as keyof typeof REFUND_STATUS_META]?.type ?? 'info'"
                >
                  {{
                    REFUND_STATUS_META[row.refundStatus as keyof typeof REFUND_STATUS_META]?.label ??
                    row.refundStatus
                  }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="金额" width="100" align="right">
              <template #default="{ row }">
                <span class="mono-text">{{ formatConsumerPrice(row.amount) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="退款渠道" min-width="140">
              <template #default="{ row }">
                <span>{{ REFUND_CHANNEL_LABEL[row.refundChannel] ?? row.refundChannel }}</span>
              </template>
            </el-table-column>
            <el-table-column label="完成时间" min-width="155">
              <template #default="{ row }">
                <span class="mono-text">
                  {{ formatUtcDateTimeInZone(row.completedAt || row.requestedAt, detail.venueZoneId) }}
                </span>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <div class="section-block meta-block">
          <h3 class="section-subtitle meta-subtitle">内部标识与归属</h3>
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="订单 ID">
              <span class="mono-text">{{ detail.orderId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="关联预约 ID">
              <span class="mono-text">{{ detail.bookingId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="下单用户 ID">
              <span class="mono-text">{{ detail.userId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="归属商家 ID">
              <span class="mono-text">{{ detail.merchantIdSnapshot }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="场馆 / 场地 ID" :span="2">
              <span class="mono-text">{{ detail.venueId }} / {{ detail.courtId }}（{{ detail.venueZoneId }}）</span>
            </el-descriptions-item>
          </el-descriptions>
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
  font-weight: 700;
  color: var(--svp-ink);
}

.amount-highlight {
  font-weight: 700;
  color: var(--svp-primary);
}

.section-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.section-subtitle {
  margin: 0;
  font-size: 14px;
  font-weight: 700;
  color: var(--svp-ink);
}

.meta-block {
  padding-top: 8px;
  border-top: 1px dashed var(--svp-border);
}

.meta-subtitle {
  font-size: 13px;
  color: var(--svp-text-secondary);
}

.empty-text {
  font-size: 12.5px;
  color: var(--svp-text-muted);
}

.mono-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}
</style>

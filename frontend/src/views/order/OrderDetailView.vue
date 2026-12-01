<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { ArrowLeft, Calendar, Clock, Refresh } from '@element-plus/icons-vue';
import { orderApi } from '@/api/order';
import { isApiRequestError } from '@/types/api';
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

const route = useRoute();
const router = useRouter();

const orderId = computed(() => String(route.params.orderId || ''));
const loading = ref(false);
const errorMessage = ref('');
const order = ref<OrderDetail | null>(null);
const nowMs = ref(Date.now());

let countdownTimer: ReturnType<typeof setInterval> | null = null;

const remainingSeconds = computed(() => {
  if (!order.value || order.value.orderStatus !== 'PENDING_PAYMENT') {
    return 0;
  }
  const deadlineMs = new Date(order.value.paymentDeadline).getTime();
  if (Number.isNaN(deadlineMs)) {
    return 0;
  }
  return Math.max(0, Math.floor((deadlineMs - nowMs.value) / 1000));
});

const countdownText = computed(() => {
  const totalSec = remainingSeconds.value;
  const mins = Math.floor(totalSec / 60);
  const secs = totalSec % 60;
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
});

const statusBanner = computed<{
  type: 'info' | 'success' | 'warning';
  title: string;
  description: string;
}>(() => {
  if (!order.value) {
    return { type: 'info', title: '', description: '' };
  }
  if (order.value.orderStatus === 'PAID') {
    return {
      type: 'success',
      title: '订单已支付',
      description: `支付完成时间：${formatUtcDateTimeInZone(order.value.paidAt, order.value.venueZoneId)}`,
    };
  }
  if (order.value.orderStatus === 'CLOSED') {
    const reasonText = order.value.closeReason
      ? ORDER_CLOSE_REASON_LABEL[order.value.closeReason]
      : '已关闭';
    return {
      type: 'info',
      title: `订单已关闭（${reasonText}）`,
      description: `关闭时间：${formatUtcDateTimeInZone(order.value.closedAt, order.value.venueZoneId)}`,
    };
  }
  if (remainingSeconds.value <= 0) {
    return {
      type: 'warning',
      title: '支付截止时间已到',
      description: '系统将自动关闭该超时订单并释放锁定时间片，请刷新状态确认。',
    };
  }
  return {
    type: 'warning',
    title: `待支付 · 剩余时间 ${countdownText.value}`,
    description: `请在 ${formatUtcDateTimeInZone(order.value.paymentDeadline, order.value.venueZoneId)} 前完成支付，超时将自动关单并释放场地。`,
  };
});

function startCountdownIfNeeded(): void {
  stopCountdown();
  if (order.value?.orderStatus === 'PENDING_PAYMENT') {
    nowMs.value = Date.now();
    countdownTimer = setInterval(() => {
      nowMs.value = Date.now();
    }, 1000);
  }
}

function stopCountdown(): void {
  if (countdownTimer !== null) {
    clearInterval(countdownTimer);
    countdownTimer = null;
  }
}

async function fetchOrderDetail(): Promise<void> {
  if (!orderId.value) {
    return;
  }
  loading.value = true;
  errorMessage.value = '';
  try {
    order.value = await orderApi.getMyOrderDetail(orderId.value);
    startCountdownIfNeeded();
  } catch (error) {
    order.value = null;
    stopCountdown();
    errorMessage.value = isApiRequestError(error) ? error.message : '加载订单详情失败';
    ElMessage.error(errorMessage.value);
  } finally {
    loading.value = false;
  }
}

function goToBookings(): void {
  void router.push({ name: 'bookings' });
}

function goToVenue(): void {
  if (!order.value) {
    void router.push({ name: 'venues' });
    return;
  }
  void router.push({ name: 'venue-detail', params: { venueId: order.value.venueId } });
}

watch(
  () => orderId.value,
  () => {
    void fetchOrderDetail();
  },
);

onMounted(() => {
  void fetchOrderDetail();
});

onBeforeUnmount(() => {
  stopCountdown();
});
</script>

<template>
  <div class="order-detail-page">
    <div class="top-nav-bar">
      <el-button link :icon="ArrowLeft" class="back-btn" @click="goToBookings">
        返回我的预约
      </el-button>
      <div class="nav-right-actions">
        <el-button :icon="Refresh" :loading="loading" @click="fetchOrderDetail">
          刷新订单状态
        </el-button>
      </div>
    </div>

    <section v-loading="loading" class="svp-card detail-card">
      <el-empty v-if="!loading && errorMessage" :description="errorMessage">
        <el-button type="primary" @click="goToBookings">返回我的预约</el-button>
      </el-empty>

      <template v-else-if="order">
        <div class="order-head">
          <div>
            <div class="order-no-line">
              <span class="order-label">订单编号</span>
              <span class="order-no mono-text">{{ order.orderNo }}</span>
            </div>
            <h1 class="order-title">
              {{ order.venueNameSnapshot }} ·
              {{ formatCourtDisplayName(order.sportTypeSnapshot, order.courtCodeSnapshot) }}
            </h1>
          </div>
          <el-tag :type="ORDER_STATUS_META[order.orderStatus]?.type ?? 'info'" size="large">
            {{ ORDER_STATUS_META[order.orderStatus]?.label ?? order.orderStatus }}
          </el-tag>
        </div>

        <el-alert
          :type="statusBanner.type"
          :title="statusBanner.title"
          :description="statusBanner.description"
          :closable="false"
          show-icon
        />

        <el-descriptions :column="2" border class="order-descriptions">
          <el-descriptions-item label="订单总额">
            <span class="total-amount mono-text">{{ formatConsumerPrice(order.totalAmount) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="运动类型">
            {{ SPORT_TYPE_LABEL_MAP[order.sportTypeSnapshot] ?? order.sportTypeSnapshot }}
          </el-descriptions-item>
          <el-descriptions-item label="营业日（场馆当地）">
            <span class="mono-text">{{ order.businessDate }}</span>（{{ order.venueZoneId }}）
          </el-descriptions-item>
          <el-descriptions-item label="时间片数量">
            共 {{ order.slotCount }} 小时
          </el-descriptions-item>
          <el-descriptions-item label="关联预约 ID">
            <span class="mono-text">{{ order.bookingId }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="创建时间">
            <span class="mono-text">{{ formatUtcDateTimeInZone(order.createdAt, order.venueZoneId) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="支付截止时刻">
            <span class="mono-text">{{ formatUtcDateTimeInZone(order.paymentDeadline, order.venueZoneId) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="订单 ID">
            <span class="mono-text">{{ order.orderId }}</span>
          </el-descriptions-item>
        </el-descriptions>

        <div class="section-block">
          <h2 class="section-title">
            <el-icon><Clock /></el-icon>
            <span>不可变逐片价格快照</span>
          </h2>
          <el-table :data="order.priceSnapshots" border size="small">
            <el-table-column label="场馆当地时段" min-width="180">
              <template #default="{ row }">
                <span class="mono-text">
                  {{ formatUtcSlotInVenueZone(row.slotStartAtUtc, row.slotEndAtUtc, order.venueZoneId) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="预约片 ID" min-width="180">
              <template #default="{ row }">
                <span class="mono-text">{{ row.bookingSlotId }}</span>
              </template>
            </el-table-column>
            <el-table-column label="成交单价" width="130" align="right">
              <template #default="{ row }">
                <span class="mono-text">{{ formatConsumerPrice(row.unitAmount) }}</span>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <div class="section-block">
          <h2 class="section-title">
            <el-icon><Calendar /></el-icon>
            <span>支付尝试留痕（{{ order.payments.length }} 条）</span>
          </h2>
          <el-table :data="order.payments" border size="small">
            <el-table-column label="支付记录 ID" min-width="170">
              <template #default="{ row }">
                <span class="mono-text">{{ row.paymentId }}</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="130">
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
            <el-table-column label="金额" width="120" align="right">
              <template #default="{ row }">
                <span class="mono-text">{{ formatConsumerPrice(row.amount) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="请求时间" min-width="170">
              <template #default="{ row }">
                <span class="mono-text">
                  {{ formatUtcDateTimeInZone(row.requestedAt, order.venueZoneId) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="失败原因编码" min-width="140">
              <template #default="{ row }">
                <span class="mono-text">{{ row.failureCode || '-' }}</span>
              </template>
            </el-table-column>
            <template #empty>
              <span class="empty-payments-text">暂无支付尝试记录</span>
            </template>
          </el-table>
        </div>

        <div class="action-footer">
          <el-button @click="goToVenue">查看场馆详情</el-button>
          <div class="action-footer-right">
            <template v-if="order.orderStatus === 'PENDING_PAYMENT'">
              <el-button disabled>取消订单（阶段 3 接入）</el-button>
              <el-button type="primary" disabled>模拟支付（阶段 3 接入）</el-button>
            </template>
          </div>
        </div>
      </template>
    </section>
  </div>
</template>

<style scoped>
.order-detail-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.top-nav-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}

.back-btn {
  padding: 0;
  font-size: 13.5px;
}

.detail-card {
  padding: 22px 24px;
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.order-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  flex-wrap: wrap;
  gap: 12px;
}

.order-no-line {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;
  color: var(--svp-text-muted);
}

.order-title {
  margin: 6px 0 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.total-amount {
  font-size: 18px;
  font-weight: 700;
  color: var(--el-color-primary);
}

.section-block {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.section-title {
  margin: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.empty-payments-text {
  font-size: 12.5px;
  color: var(--svp-text-muted);
}

.action-footer {
  padding-top: 8px;
  border-top: 1px solid var(--svp-border);
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}

.action-footer-right {
  display: flex;
  gap: 10px;
}

.mono-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}
</style>

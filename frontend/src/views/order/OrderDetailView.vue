<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import { ArrowLeft, Calendar, Check, Clock, Close, Refresh } from '@element-plus/icons-vue';
import { bookingApi } from '@/api/booking';
import { orderApi } from '@/api/order';
import { isApiRequestError } from '@/types/api';
import {
  BOOKING_STATUS_META,
  formatUtcDateTimeInZone,
  formatUtcSlotInVenueZone,
  type BookingDetail,
  type BookingStatus,
} from '@/types/booking';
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

const CLOSED_BOOKING_STATUSES: ReadonlySet<BookingStatus> = new Set([
  'CANCELLED',
  'EXPIRED',
  'CREATE_FAILED',
]);

const orderId = computed(() => String(route.params.orderId || ''));
const loading = ref(false);
const loadingBooking = ref(false);
const syncingBooking = ref(false);
const payingOrder = ref(false);
const cancellingOrder = ref(false);
const errorMessage = ref('');
const order = ref<OrderDetail | null>(null);
const booking = ref<BookingDetail | null>(null);
const nowMs = ref(Date.now());

let countdownTimer: ReturnType<typeof setInterval> | null = null;
let bookingPollTimer: ReturnType<typeof setTimeout> | null = null;
let timeoutPollTimer: ReturnType<typeof setTimeout> | null = null;
let timeoutRefreshTriggered = false;

let cachedPayKeyOrderId = '';
let cachedPayIdempotencyKey = '';
let cachedCancelKeyOrderId = '';
let cachedCancelIdempotencyKey = '';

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

const isBookingClosed = computed(() =>
  booking.value ? CLOSED_BOOKING_STATUSES.has(booking.value.bookingStatus) : false,
);

const statusBanner = computed<{
  type: 'info' | 'success' | 'warning';
  title: string;
  description: string;
}>(() => {
  if (!order.value) {
    return { type: 'info', title: '', description: '' };
  }
  if (order.value.orderStatus === 'PAID') {
    const paidAtText = formatUtcDateTimeInZone(order.value.paidAt, order.value.venueZoneId);
    if (booking.value?.bookingStatus === 'CONFIRMED') {
      return {
        type: 'success',
        title: '订单已支付，预约已确认生效',
        description: `支付完成时间：${paidAtText}，场馆时间片已正式锁定。`,
      };
    }
    return {
      type: 'warning',
      title: '订单已支付，预约确认中',
      description: syncingBooking.value
        ? `支付完成时间：${paidAtText}，正在等待异步消息确认时间片占用并自动同步状态…`
        : `支付完成时间：${paidAtText}，正在等待异步消息确认时间片占用，请稍后刷新查看。`,
    };
  }
  if (order.value.orderStatus === 'CLOSED') {
    const reasonText = order.value.closeReason
      ? ORDER_CLOSE_REASON_LABEL[order.value.closeReason]
      : '已关闭';
    const closedAtText = formatUtcDateTimeInZone(order.value.closedAt, order.value.venueZoneId);
    if (isBookingClosed.value) {
      return {
        type: 'info',
        title: `订单已关闭（${reasonText}），锁定时间片已释放`,
        description: `关闭时间：${closedAtText}`,
      };
    }
    return {
      type: 'info',
      title: `订单已关闭（${reasonText}），正在同步释放锁定时间片`,
      description: `关闭时间：${closedAtText}`,
    };
  }
  if (remainingSeconds.value <= 0) {
    return {
      type: 'warning',
      title: '支付截止时间已到',
      description: '系统正在自动关闭超时订单并释放时间片，请稍候或点击刷新状态确认。',
    };
  }
  return {
    type: 'warning',
    title: `待支付 · 剩余时间 ${countdownText.value}`,
    description: `请在 ${formatUtcDateTimeInZone(order.value.paymentDeadline, order.value.venueZoneId)} 前完成支付，超时将自动关单并释放场地。`,
  };
});

function generateActionIdempotencyKey(prefix: 'pay' | 'cancel'): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 12)}`;
}

function resolvePayIdempotencyKey(targetOrderId: string): string {
  if (cachedPayKeyOrderId !== targetOrderId || !cachedPayIdempotencyKey) {
    cachedPayKeyOrderId = targetOrderId;
    cachedPayIdempotencyKey = generateActionIdempotencyKey('pay');
  }
  return cachedPayIdempotencyKey;
}

function resolveCancelIdempotencyKey(targetOrderId: string): string {
  if (cachedCancelKeyOrderId !== targetOrderId || !cachedCancelIdempotencyKey) {
    cachedCancelKeyOrderId = targetOrderId;
    cachedCancelIdempotencyKey = generateActionIdempotencyKey('cancel');
  }
  return cachedCancelIdempotencyKey;
}

function resetIdempotencyCaches(): void {
  cachedPayKeyOrderId = '';
  cachedPayIdempotencyKey = '';
  cachedCancelKeyOrderId = '';
  cachedCancelIdempotencyKey = '';
}

function stopCountdown(): void {
  if (countdownTimer !== null) {
    clearInterval(countdownTimer);
    countdownTimer = null;
  }
}

function stopBookingSyncPolling(): void {
  if (bookingPollTimer !== null) {
    clearTimeout(bookingPollTimer);
    bookingPollTimer = null;
  }
  syncingBooking.value = false;
}

function stopTimeoutRefreshPolling(): void {
  if (timeoutPollTimer !== null) {
    clearTimeout(timeoutPollTimer);
    timeoutPollTimer = null;
  }
}

function clearAllTimers(): void {
  stopCountdown();
  stopBookingSyncPolling();
  stopTimeoutRefreshPolling();
}

function shouldSyncBooking(): boolean {
  if (!order.value || !booking.value) {
    return false;
  }
  if (order.value.orderStatus === 'PAID') {
    return booking.value.bookingStatus !== 'CONFIRMED';
  }
  if (order.value.orderStatus === 'CLOSED') {
    return !CLOSED_BOOKING_STATUSES.has(booking.value.bookingStatus);
  }
  return false;
}

function startCountdownIfNeeded(): void {
  stopCountdown();
  if (order.value?.orderStatus !== 'PENDING_PAYMENT') {
    stopTimeoutRefreshPolling();
    return;
  }
  nowMs.value = Date.now();
  if (remainingSeconds.value <= 0 && !timeoutRefreshTriggered) {
    timeoutRefreshTriggered = true;
    startTimeoutRefreshPolling();
    return;
  }
  countdownTimer = setInterval(() => {
    nowMs.value = Date.now();
    if (remainingSeconds.value <= 0 && !timeoutRefreshTriggered) {
      timeoutRefreshTriggered = true;
      stopCountdown();
      startTimeoutRefreshPolling();
    }
  }, 1000);
}

function startTimeoutRefreshPolling(attempt = 0): void {
  stopTimeoutRefreshPolling();
  if (!order.value || order.value.orderStatus !== 'PENDING_PAYMENT' || attempt >= 5) {
    return;
  }
  const delayMs = attempt === 0 ? 1500 : 3000;
  timeoutPollTimer = setTimeout(async () => {
    await refreshOrderAndBooking(true);
    if (order.value?.orderStatus === 'PENDING_PAYMENT') {
      startTimeoutRefreshPolling(attempt + 1);
    }
  }, delayMs);
}

function startBookingSyncPolling(attempt = 0): void {
  stopBookingSyncPolling();
  if (!shouldSyncBooking() || !order.value || attempt >= 12) {
    return;
  }
  const targetOrderStatus = order.value.orderStatus;
  const targetBookingId = order.value.bookingId;
  syncingBooking.value = true;
  bookingPollTimer = setTimeout(async () => {
    await loadBookingDetail(targetBookingId);
    if (!order.value || order.value.orderStatus !== targetOrderStatus) {
      syncingBooking.value = false;
      return;
    }
    if (targetOrderStatus === 'PAID' && booking.value?.bookingStatus === 'CONFIRMED') {
      syncingBooking.value = false;
      ElMessage.success('预约已确认生效');
      return;
    }
    if (targetOrderStatus === 'CLOSED' && isBookingClosed.value) {
      syncingBooking.value = false;
      ElMessage.info('锁定时间片已释放');
      return;
    }
    startBookingSyncPolling(attempt + 1);
  }, 1500);
}

async function loadBookingDetail(bookingId: string): Promise<void> {
  if (!bookingId) {
    booking.value = null;
    return;
  }
  loadingBooking.value = true;
  try {
    booking.value = await bookingApi.getBookingDetail(bookingId);
  } catch {
    // 预约状态查询失败不阻断订单主视图展示
  } finally {
    loadingBooking.value = false;
  }
}

async function syncOrderAndBookingAfterLoad(): Promise<void> {
  if (!order.value) {
    booking.value = null;
    clearAllTimers();
    return;
  }
  startCountdownIfNeeded();
  await loadBookingDetail(order.value.bookingId);
  if (shouldSyncBooking()) {
    startBookingSyncPolling();
  } else {
    stopBookingSyncPolling();
  }
}

async function refreshOrderAndBooking(silent = false): Promise<void> {
  if (!orderId.value) {
    return;
  }
  if (!silent) {
    loading.value = true;
  }
  errorMessage.value = '';
  try {
    order.value = await orderApi.getMyOrderDetail(orderId.value);
    await syncOrderAndBookingAfterLoad();
  } catch (error) {
    if (!silent) {
      order.value = null;
      booking.value = null;
      clearAllTimers();
      errorMessage.value = isApiRequestError(error) ? error.message : '加载订单详情失败';
      ElMessage.error(errorMessage.value);
    }
  } finally {
    if (!silent) {
      loading.value = false;
    }
  }
}

async function handlePayOrder(): Promise<void> {
  if (!order.value || payingOrder.value || cancellingOrder.value || remainingSeconds.value <= 0) {
    return;
  }
  const currentOrder = order.value;
  try {
    await ElMessageBox.confirm(
      `确认模拟支付订单 ${currentOrder.orderNo}？\n场馆场地：${currentOrder.venueNameSnapshot} · ${formatCourtDisplayName(currentOrder.sportTypeSnapshot, currentOrder.courtCodeSnapshot)}\n应付金额：${formatConsumerPrice(currentOrder.totalAmount)}`,
      '确认模拟支付',
      {
        confirmButtonText: '确认支付',
        cancelButtonText: '暂不支付',
        type: 'info',
      },
    );
  } catch {
    return;
  }

  const key = resolvePayIdempotencyKey(currentOrder.orderId);
  payingOrder.value = true;
  try {
    await orderApi.payOrder(currentOrder.orderId, { amount: currentOrder.totalAmount }, key);
    cachedPayIdempotencyKey = '';
    ElMessage.success('模拟支付成功，正在同步预约确认状态');
    await refreshOrderAndBooking(true);
  } catch (error) {
    const message = isApiRequestError(error) ? error.message : '模拟支付失败，请稍后重试';
    if (isApiRequestError(error) && error.status === 409) {
      cachedPayIdempotencyKey = '';
      ElMessage.warning(message);
      await refreshOrderAndBooking(true);
    } else {
      ElMessage.error(message);
    }
  } finally {
    payingOrder.value = false;
  }
}

async function handleCancelOrder(): Promise<void> {
  if (!order.value || cancellingOrder.value || payingOrder.value || remainingSeconds.value <= 0) {
    return;
  }
  const currentOrder = order.value;
  try {
    await ElMessageBox.confirm(
      `确定取消待支付订单 ${currentOrder.orderNo} 吗？取消后将立即关闭订单并释放已锁定的时间片。`,
      '取消未支付订单',
      {
        confirmButtonText: '确认取消订单',
        cancelButtonText: '继续保留',
        type: 'warning',
      },
    );
  } catch {
    return;
  }

  const key = resolveCancelIdempotencyKey(currentOrder.orderId);
  cancellingOrder.value = true;
  try {
    order.value = await orderApi.cancelOrder(currentOrder.orderId, key);
    cachedCancelIdempotencyKey = '';
    ElMessage.success('订单已取消，正在释放锁定时间片');
    await syncOrderAndBookingAfterLoad();
  } catch (error) {
    const message = isApiRequestError(error) ? error.message : '取消订单失败，请稍后重试';
    if (isApiRequestError(error) && error.status === 409) {
      cachedCancelIdempotencyKey = '';
      ElMessage.warning(message);
      await refreshOrderAndBooking(true);
    } else {
      ElMessage.error(message);
    }
  } finally {
    cancellingOrder.value = false;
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
    clearAllTimers();
    timeoutRefreshTriggered = false;
    resetIdempotencyCaches();
    booking.value = null;
    void refreshOrderAndBooking();
  },
);

onMounted(() => {
  void refreshOrderAndBooking();
});

onBeforeUnmount(() => {
  clearAllTimers();
});
</script>

<template>
  <div class="order-detail-page">
    <div class="top-nav-bar">
      <el-button link :icon="ArrowLeft" class="back-btn" @click="goToBookings">
        返回我的预约
      </el-button>
      <div class="nav-right-actions">
        <el-button :icon="Refresh" :loading="loading || loadingBooking" @click="refreshOrderAndBooking()">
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
          <div class="head-status-tags">
            <el-tag :type="ORDER_STATUS_META[order.orderStatus]?.type ?? 'info'" size="large">
              订单：{{ ORDER_STATUS_META[order.orderStatus]?.label ?? order.orderStatus }}
            </el-tag>
            <el-tag
              v-if="booking"
              :type="BOOKING_STATUS_META[booking.bookingStatus]?.type ?? 'info'"
              size="large"
              effect="plain"
            >
              预约：{{ BOOKING_STATUS_META[booking.bookingStatus]?.label ?? booking.bookingStatus }}
            </el-tag>
          </div>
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
          <el-descriptions-item label="关联预约状态">
            <el-tag
              v-if="booking"
              size="small"
              :type="BOOKING_STATUS_META[booking.bookingStatus]?.type ?? 'info'"
            >
              {{ BOOKING_STATUS_META[booking.bookingStatus]?.label ?? booking.bookingStatus }}
            </el-tag>
            <span v-else class="empty-payments-text">
              {{ loadingBooking ? '加载中…' : '暂未获取' }}
            </span>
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
          <el-descriptions-item label="状态更新时间">
            <span class="mono-text">{{ formatUtcDateTimeInZone(order.updatedAt, order.venueZoneId) }}</span>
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
              <el-button
                :icon="Close"
                :loading="cancellingOrder"
                :disabled="payingOrder || remainingSeconds <= 0"
                @click="handleCancelOrder"
              >
                取消订单
              </el-button>
              <el-button
                type="primary"
                :icon="Check"
                :loading="payingOrder"
                :disabled="cancellingOrder || remainingSeconds <= 0"
                @click="handlePayOrder"
              >
                模拟支付
              </el-button>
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

.head-status-tags {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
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

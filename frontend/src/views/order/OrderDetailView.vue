<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  ArrowLeft,
  Calendar,
  Check,
  CircleCheckFilled,
  Clock,
  Close,
  CopyDocument,
  InfoFilled,
  Refresh,
  WarningFilled,
} from '@element-plus/icons-vue';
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
  getOrderBusinessStatusMeta,
  REFUND_CHANNEL_LABEL,
  type OrderDetail,
} from '@/types/order';
import { SPORT_TYPE_LABEL_MAP } from '@/types/venue';
import { getSportCoverImage } from '@/utils/sportMedia';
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
const cancellingPaidBooking = ref(false);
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
let cachedPostPayCancelKeyBookingId = '';
let cachedPostPayCancelIdempotencyKey = '';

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

const isOrderRefunded = computed(() => order.value?.refundStatus === 'REFUNDED');
const isBookingCancelPending = computed(() => booking.value?.bookingStatus === 'CANCEL_PENDING');
const isPostPayCancelConverging = computed(
  () =>
    isBookingCancelPending.value ||
    (isOrderRefunded.value && booking.value !== null && booking.value.bookingStatus !== 'CANCELLED'),
);

const primaryRefundRecord = computed(() => {
  const refunds = order.value?.refunds ?? [];
  return refunds.find((item) => item.refundStatus === 'SUCCEEDED') ?? refunds[0] ?? null;
});

const earliestSlotStartUtc = computed(() => {
  const bookingFirst = booking.value?.slots?.[0]?.slotStartAtUtc;
  if (bookingFirst) {
    return bookingFirst;
  }
  return order.value?.priceSnapshots?.[0]?.slotStartAtUtc ?? null;
});

const cancelDeadlineUtc = computed(() => {
  if (booking.value?.cancelDeadlineAt) {
    return booking.value.cancelDeadlineAt;
  }
  if (!earliestSlotStartUtc.value) {
    return null;
  }
  const startMs = new Date(earliestSlotStartUtc.value).getTime();
  if (Number.isNaN(startMs)) {
    return null;
  }
  return new Date(startMs - 2 * 3600 * 1000).toISOString();
});

const paidCancelEligibility = computed<{
  visible: boolean;
  status: 'eligible' | 'processing' | 'refunded' | 'ineligible';
  reason: string;
  deadlineText: string;
}>(() => {
  if (!order.value || order.value.orderStatus !== 'PAID') {
    return { visible: false, status: 'ineligible', reason: '', deadlineText: '' };
  }
  const zoneId = order.value.venueZoneId;
  const deadlineText = cancelDeadlineUtc.value
    ? formatUtcDateTimeInZone(cancelDeadlineUtc.value, zoneId)
    : '-';

  if (isOrderRefunded.value && booking.value?.bookingStatus === 'CANCELLED') {
    return {
      visible: false,
      status: 'refunded',
      reason: '',
      deadlineText,
    };
  }
  if (isPostPayCancelConverging.value || order.value.refundStatus === 'REFUNDING') {
    return {
      visible: true,
      status: 'processing',
      reason: '正在办理取消预约与全额退款，处理完成后将自动释放场地时段。',
      deadlineText,
    };
  }
  if (!booking.value || booking.value.bookingStatus !== 'CONFIRMED') {
    return {
      visible: true,
      status: 'ineligible',
      reason:
        booking.value?.bookingStatus === 'CONFIRMING'
          ? '正在为您确认场地，确认完成后可查看是否支持取消。'
          : '当前预约状态不支持发起支付后取消。',
      deadlineText,
    };
  }

  const startMs = earliestSlotStartUtc.value ? new Date(earliestSlotStartUtc.value).getTime() : NaN;
  const deadlineMs = cancelDeadlineUtc.value ? new Date(cancelDeadlineUtc.value).getTime() : NaN;
  const currentMs = nowMs.value;

  if (!Number.isNaN(startMs) && currentMs >= startMs) {
    return {
      visible: true,
      status: 'ineligible',
      reason: '预约时间已开始，不支持主动取消与退款。',
      deadlineText,
    };
  }
  if (!Number.isNaN(deadlineMs) && currentMs > deadlineMs) {
    return {
      visible: true,
      status: 'ineligible',
      reason: `距离预约开始不足 2 小时（已超过可取消截止时间 ${deadlineText}），不支持主动取消。`,
      deadlineText,
    };
  }
  return {
    visible: true,
    status: 'eligible',
    reason: `可在 ${deadlineText} 前免费整笔取消，取消后全额退款将原路退回。`,
    deadlineText,
  };
});

const friendlyOrderMeta = computed(() => {
  if (!order.value) {
    return { label: '', type: 'info' as const };
  }
  return getOrderBusinessStatusMeta(
    order.value.orderStatus,
    order.value.closeReason,
    order.value.refundStatus,
  );
});

const heroState = computed<{
  tone: 'pending' | 'confirming' | 'confirmed' | 'closed';
  title: string;
  subtitle: string;
}>(() => {
  if (!order.value) {
    return { tone: 'closed', title: '', subtitle: '' };
  }
  if (order.value.orderStatus === 'PAID') {
    if (isOrderRefunded.value && booking.value?.bookingStatus === 'CANCELLED') {
      return {
        tone: 'closed',
        title: '预约已取消',
        subtitle: `已为您取消本次预约，全额退款 ${formatConsumerPrice(order.value.refundedAmount ?? order.value.totalAmount)} 已退回原支付渠道，场地时段已释放。`,
      };
    }
    if (isPostPayCancelConverging.value || order.value.refundStatus === 'REFUNDING') {
      return {
        tone: 'confirming',
        title: '取消处理中',
        subtitle: '正在办理取消预约与原路全额退款，请稍候查看最终结果。',
      };
    }
    if (booking.value?.bookingStatus === 'CONFIRMED') {
      return {
        tone: 'confirmed',
        title: '预约已确认',
        subtitle: '已为您正式锁定场地时段，请按预约时间前往场馆签到开练。',
      };
    }
    return {
      tone: 'confirming',
      title: '支付成功，正在确认场地',
      subtitle: syncingBooking.value
        ? '已收到您的付款，正在为您同步最终预约结果，请稍候…'
        : '已收到您的付款，正在为您锁定场馆位置，可点击右上角刷新查看最新进度。',
    };
  }
  if (order.value.orderStatus === 'CLOSED') {
    if (order.value.closeReason === 'USER_CANCEL') {
      return {
        tone: 'closed',
        title: '订单已取消',
        subtitle: isBookingClosed.value
          ? '您已取消本次预约，所选场地已重新开放给其他球友。'
          : '您已取消本次预约，正在为您释放所选场地。',
      };
    }
    return {
      tone: 'closed',
      title: '预约已过期',
      subtitle: isBookingClosed.value
        ? '超过 15 分钟未完成支付，订单已自动关闭，如需打球请重新选择时段。'
        : '订单已超时关闭，正在释放所选场地，如需打球请重新预约。',
    };
  }
  if (remainingSeconds.value <= 0) {
    return {
      tone: 'pending',
      title: '支付时间已到',
      subtitle: '订单即将自动关闭，请稍候或点击刷新确认最新状态。',
    };
  }
  return {
    tone: 'pending',
    title: '等待支付',
    subtitle: `已为您暂时锁定场地，请在 ${formatUtcDateTimeInZone(order.value.paymentDeadline, order.value.venueZoneId)} 前完成支付。`,
  };
});

function generateActionIdempotencyKey(prefix: 'pay' | 'cancel' | 'bk-cancel'): string {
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

function resolvePostPayCancelIdempotencyKey(targetBookingId: string): string {
  if (cachedPostPayCancelKeyBookingId !== targetBookingId || !cachedPostPayCancelIdempotencyKey) {
    cachedPostPayCancelKeyBookingId = targetBookingId;
    cachedPostPayCancelIdempotencyKey = generateActionIdempotencyKey('bk-cancel');
  }
  return cachedPostPayCancelIdempotencyKey;
}

function resetIdempotencyCaches(): void {
  cachedPayKeyOrderId = '';
  cachedPayIdempotencyKey = '';
  cachedCancelKeyOrderId = '';
  cachedCancelIdempotencyKey = '';
  cachedPostPayCancelKeyBookingId = '';
  cachedPostPayCancelIdempotencyKey = '';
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
    if (
      order.value.refundStatus === 'REFUNDED' ||
      order.value.refundStatus === 'REFUNDING' ||
      booking.value.bookingStatus === 'CANCEL_PENDING'
    ) {
      return booking.value.bookingStatus !== 'CANCELLED';
    }
    return booking.value.bookingStatus !== 'CONFIRMED' && booking.value.bookingStatus !== 'CANCELLED';
  }
  if (order.value.orderStatus === 'CLOSED') {
    return !CLOSED_BOOKING_STATUSES.has(booking.value.bookingStatus);
  }
  return false;
}

function startCountdownIfNeeded(): void {
  stopCountdown();
  if (!order.value) {
    stopTimeoutRefreshPolling();
    return;
  }
  if (order.value.orderStatus === 'PAID') {
    stopTimeoutRefreshPolling();
    nowMs.value = Date.now();
    countdownTimer = setInterval(() => {
      nowMs.value = Date.now();
    }, 15000);
    return;
  }
  if (order.value.orderStatus !== 'PENDING_PAYMENT') {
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
  if (!shouldSyncBooking() || !order.value || attempt >= 16) {
    return;
  }
  const targetOrderStatus = order.value.orderStatus;
  const targetBookingId = order.value.bookingId;
  const expectingPostPayCancel =
    isPostPayCancelConverging.value || order.value.refundStatus === 'REFUNDING';
  syncingBooking.value = true;
  bookingPollTimer = setTimeout(async () => {
    if (expectingPostPayCancel && orderId.value) {
      try {
        order.value = await orderApi.getMyOrderDetail(orderId.value);
      } catch {
        // 忽略单次静默刷新失败，继续等待下次同步
      }
    }
    await loadBookingDetail(targetBookingId);
    if (!order.value || order.value.orderStatus !== targetOrderStatus) {
      syncingBooking.value = false;
      return;
    }
    if (targetOrderStatus === 'PAID') {
      if (order.value.refundStatus === 'REFUNDED' && booking.value?.bookingStatus === 'CANCELLED') {
        syncingBooking.value = false;
        ElMessage.success('预约已取消，全额退款已退回');
        return;
      }
      if (
        expectingPostPayCancel &&
        booking.value?.bookingStatus === 'CONFIRMED' &&
        order.value.refundStatus !== 'REFUNDED'
      ) {
        syncingBooking.value = false;
        ElMessage.warning('取消未完成，预约保持已确认状态');
        return;
      }
      if (!expectingPostPayCancel && booking.value?.bookingStatus === 'CONFIRMED') {
        syncingBooking.value = false;
        ElMessage.success('预约已确认生效');
        return;
      }
    }
    if (targetOrderStatus === 'CLOSED' && isBookingClosed.value) {
      syncingBooking.value = false;
      ElMessage.info('订单已关闭，场地已释放');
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
    // 预约状态查询失败不阻断订单展示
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
      `确认支付 ${formatConsumerPrice(currentOrder.totalAmount)} 预订「${currentOrder.venueNameSnapshot} · ${formatCourtDisplayName(currentOrder.sportTypeSnapshot, currentOrder.courtCodeSnapshot)}」吗？（当前为体验支付，不会产生真实扣款）`,
      '确认支付订单',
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
    ElMessage.success('支付成功，正在为您确认场地');
    await refreshOrderAndBooking(true);
  } catch (error) {
    const message = isApiRequestError(error) ? error.message : '支付未能完成，请稍后重试';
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
      `确定取消本次预约订单吗？取消后将立即释放您所选的场地时段。`,
      '取消订单',
      {
        confirmButtonText: '确认取消',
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
    ElMessage.success('订单已取消');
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

async function handleCancelPaidBooking(): Promise<void> {
  if (
    !order.value ||
    !booking.value ||
    cancellingPaidBooking.value ||
    paidCancelEligibility.value.status !== 'eligible'
  ) {
    return;
  }
  const currentOrder = order.value;
  const currentBooking = booking.value;
  try {
    await ElMessageBox.confirm(
      `确定取消「${currentOrder.venueNameSnapshot} · ${formatCourtDisplayName(currentOrder.sportTypeSnapshot, currentOrder.courtCodeSnapshot)}」的整笔预约吗？确认取消后将全额退款 ${formatConsumerPrice(currentOrder.totalAmount)} 至原支付渠道，并释放全部预订时段。`,
      '确认取消预约并退款',
      {
        confirmButtonText: '确认取消并退款',
        cancelButtonText: '再想想',
        type: 'warning',
      },
    );
  } catch {
    return;
  }

  const key = resolvePostPayCancelIdempotencyKey(currentBooking.bookingId);
  cancellingPaidBooking.value = true;
  try {
    const outcome = await bookingApi.cancelBooking(currentBooking.bookingId, key);
    cachedPostPayCancelIdempotencyKey = '';
    if (outcome.pendingConvergence) {
      ElMessage.info(outcome.message || '取消预约处理中，退款结果同步完成后将释放场地');
    } else {
      ElMessage.success(outcome.message || '预约已取消，全额退款已原路退回');
    }
    await refreshOrderAndBooking(true);
  } catch (error) {
    const message = isApiRequestError(error) ? error.message : '取消预约失败，请稍后重试';
    if (isApiRequestError(error) && error.status === 409) {
      cachedPostPayCancelIdempotencyKey = '';
      ElMessage.warning(message);
      await refreshOrderAndBooking(true);
    } else {
      ElMessage.error(message);
    }
  } finally {
    cancellingPaidBooking.value = false;
  }
}

async function copyOrderNo(): Promise<void> {
  const no = order.value?.orderNo;
  if (!no) {
    return;
  }
  try {
    await navigator.clipboard.writeText(no);
    ElMessage.success('已复制订单编号');
  } catch {
    ElMessage.warning('浏览器未授权剪贴板写入');
  }
}

function goToOrders(): void {
  void router.push({ name: 'orders' });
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
      <el-button link :icon="ArrowLeft" class="back-btn" @click="goToOrders">
        返回我的订单
      </el-button>
      <div class="nav-right-actions">
        <el-button link @click="goToBookings">我的预约</el-button>
        <el-button :icon="Refresh" :loading="loading || loadingBooking" @click="refreshOrderAndBooking()">
          刷新状态
        </el-button>
      </div>
    </div>

    <div v-loading="loading" class="order-content-wrap">
      <el-empty v-if="!loading && errorMessage" :description="errorMessage" class="svp-surface-card empty-card">
        <el-button type="primary" @click="goToOrders">返回我的订单</el-button>
      </el-empty>

      <template v-else-if="order">
        <!-- 1. 结果导向顶部状态英雄条 -->
        <section class="status-hero" :class="`is-${heroState.tone}`">
          <div class="hero-left">
            <div class="hero-icon-badge">
              <el-icon v-if="heroState.tone === 'confirmed'"><CircleCheckFilled /></el-icon>
              <el-icon v-else-if="heroState.tone === 'pending'"><Clock /></el-icon>
              <el-icon v-else-if="heroState.tone === 'confirming'"><WarningFilled /></el-icon>
              <el-icon v-else><InfoFilled /></el-icon>
            </div>
            <div class="hero-copy">
              <div class="hero-title-row">
                <h1 class="hero-title">{{ heroState.title }}</h1>
                <el-tag
                  v-if="booking"
                  size="small"
                  :type="BOOKING_STATUS_META[booking.bookingStatus]?.type ?? 'info'"
                  effect="light"
                >
                  {{ BOOKING_STATUS_META[booking.bookingStatus]?.label ?? booking.bookingStatus }}
                </el-tag>
              </div>
              <p class="hero-subtitle">{{ heroState.subtitle }}</p>
            </div>
          </div>

          <div v-if="order.orderStatus === 'PENDING_PAYMENT'" class="countdown-box">
            <span class="countdown-label">剩余支付时间</span>
            <strong class="countdown-clock mono-text">{{ countdownText }}</strong>
          </div>

          <div v-else class="hero-amount-box">
            <span class="countdown-label">
              {{ order.orderStatus === 'PAID' ? '实付金额' : '订单金额' }}
            </span>
            <strong class="hero-amount mono-text">{{ formatConsumerPrice(order.totalAmount) }}</strong>
          </div>
        </section>

        <!-- 2. 场馆与预约信息卡 -->
        <section class="svp-surface-card venue-summary-card">
          <img
            :src="getSportCoverImage(order.sportTypeSnapshot)"
            :alt="order.venueNameSnapshot"
            class="summary-thumb"
          />
          <div class="summary-main">
            <div class="summary-tags">
              <span class="sport-pill">
                {{ SPORT_TYPE_LABEL_MAP[order.sportTypeSnapshot] ?? order.sportTypeSnapshot }}
              </span>
              <el-tag size="small" :type="friendlyOrderMeta.type">
                {{ friendlyOrderMeta.label }}
              </el-tag>
            </div>
            <h2 class="summary-venue-name" @click="goToVenue">{{ order.venueNameSnapshot }}</h2>
            <div class="summary-meta-grid">
              <div class="meta-item">
                <span class="meta-label">预订场地</span>
                <strong class="meta-val">
                  {{ formatCourtDisplayName(order.sportTypeSnapshot, order.courtCodeSnapshot) }}
                </strong>
              </div>
              <div class="meta-item">
                <span class="meta-label">预约日期</span>
                <strong class="meta-val mono-text">{{ order.businessDate }}</strong>
              </div>
              <div class="meta-item">
                <span class="meta-label">预约时长</span>
                <strong class="meta-val">共 {{ order.slotCount }} 小时</strong>
              </div>
            </div>
          </div>
          <el-button class="venue-entry-btn" @click="goToVenue">查看场馆</el-button>
        </section>

        <!-- 3. 预约时段及费用明细 -->
        <section class="svp-surface-card detail-section">
          <div class="section-head">
            <h2 class="section-title">
              <el-icon><Calendar /></el-icon>
              <span>预约时段及费用明细</span>
            </h2>
            <span class="section-tip">共 {{ order.priceSnapshots.length }} 个时段</span>
          </div>

          <div class="slot-fee-list">
            <div
              v-for="slot in order.priceSnapshots"
              :key="slot.snapshotId"
              class="slot-fee-row"
            >
              <div class="slot-time-cell">
                <span class="slot-date-text mono-text">{{ order.businessDate }}</span>
                <span class="slot-range-text mono-text">
                  {{ formatUtcSlotInVenueZone(slot.slotStartAtUtc, slot.slotEndAtUtc, order.venueZoneId) }}
                </span>
              </div>
              <div class="slot-price-cell mono-text">
                {{ formatConsumerPrice(slot.unitAmount) }}
              </div>
            </div>

            <div class="slot-total-row">
              <span>{{ order.orderStatus === 'PAID' ? '实付总额' : '应付总额' }}</span>
              <strong class="total-price mono-text">{{ formatConsumerPrice(order.totalAmount) }}</strong>
            </div>
          </div>
        </section>

        <!-- 4. 支付与退款信息摘要 -->
        <section v-if="order.orderStatus === 'PAID'" class="svp-surface-card detail-section">
          <div class="section-head">
            <h2 class="section-title">
              <el-icon><CircleCheckFilled /></el-icon>
              <span>{{ isOrderRefunded ? '退款信息' : '支付信息' }}</span>
            </h2>
            <el-tag
              v-if="isOrderRefunded"
              size="small"
              type="success"
            >
              全额退款成功
            </el-tag>
            <el-tag
              v-else-if="isPostPayCancelConverging || order.refundStatus === 'REFUNDING'"
              size="small"
              type="warning"
            >
              取消处理中
            </el-tag>
          </div>

          <div v-if="isOrderRefunded" class="payment-summary-grid is-refunded">
            <div class="pay-kv">
              <span>退款状态</span>
              <strong class="pay-ok">全额退款成功</strong>
            </div>
            <div class="pay-kv">
              <span>退款金额</span>
              <strong class="mono-text">
                {{ formatConsumerPrice(order.refundedAmount ?? order.totalAmount) }}
              </strong>
            </div>
            <div class="pay-kv">
              <span>退款去向</span>
              <strong>
                {{
                  REFUND_CHANNEL_LABEL[primaryRefundRecord?.refundChannel || 'ORIGINAL_SIMULATED'] ??
                  '原支付渠道全额退回'
                }}
              </strong>
            </div>
            <div class="pay-kv">
              <span>退款完成时间</span>
              <strong class="mono-text">
                {{ formatUtcDateTimeInZone(order.refundedAt, order.venueZoneId) }}
              </strong>
            </div>
            <div class="pay-kv">
              <span>原支付金额 / 时间</span>
              <strong class="mono-text">
                {{ formatConsumerPrice(order.totalAmount) }} ·
                {{ formatUtcDateTimeInZone(order.paidAt, order.venueZoneId) }}
              </strong>
            </div>
            <div v-if="primaryRefundRecord" class="pay-kv">
              <span>退款单号</span>
              <strong class="mono-text">{{ primaryRefundRecord.refundNo }}</strong>
            </div>
          </div>

          <div v-else class="payment-summary-grid">
            <div class="pay-kv">
              <span>支付状态</span>
              <strong class="pay-ok">支付成功</strong>
            </div>
            <div class="pay-kv">
              <span>实付金额</span>
              <strong class="mono-text">{{ formatConsumerPrice(order.totalAmount) }}</strong>
            </div>
            <div class="pay-kv">
              <span>支付时间</span>
              <strong class="mono-text">{{ formatUtcDateTimeInZone(order.paidAt, order.venueZoneId) }}</strong>
            </div>
          </div>
        </section>

        <!-- 5. 底部主操作栏（未支付 / 支付后取消退款 / 已取消重约） -->
        <section v-if="order.orderStatus === 'PENDING_PAYMENT'" class="action-bar-card">
          <div class="action-bar-left">
            <span class="pay-hint-label">应付金额</span>
            <strong class="pay-hint-amount mono-text">{{ formatConsumerPrice(order.totalAmount) }}</strong>
          </div>
          <div class="action-bar-buttons">
            <el-button
              size="large"
              :icon="Close"
              :loading="cancellingOrder"
              :disabled="payingOrder || remainingSeconds <= 0"
              @click="handleCancelOrder"
            >
              取消订单
            </el-button>
            <el-button
              type="primary"
              size="large"
              :icon="Check"
              :loading="payingOrder"
              :disabled="cancellingOrder || remainingSeconds <= 0"
              @click="handlePayOrder"
            >
              立即支付 {{ formatConsumerPrice(order.totalAmount) }}
            </el-button>
          </div>
        </section>

        <section
          v-else-if="order.orderStatus === 'PAID' && paidCancelEligibility.visible"
          class="svp-surface-card cancel-policy-card"
        >
          <div class="cancel-policy-main">
            <div class="cancel-policy-head">
              <strong class="cancel-policy-title">
                <template v-if="paidCancelEligibility.status === 'processing'">取消处理中</template>
                <template v-else-if="paidCancelEligibility.status === 'eligible'">支持免费取消预约</template>
                <template v-else>暂不可取消预约</template>
              </strong>
              <span v-if="paidCancelEligibility.status === 'eligible'" class="refund-estimate mono-text">
                预计全额退款 {{ formatConsumerPrice(order.totalAmount) }}
              </span>
            </div>
            <p class="cancel-policy-desc">{{ paidCancelEligibility.reason }}</p>
          </div>

          <div class="cancel-policy-actions">
            <el-button
              v-if="paidCancelEligibility.status === 'eligible'"
              type="danger"
              plain
              size="large"
              :icon="Close"
              :loading="cancellingPaidBooking"
              @click="handleCancelPaidBooking"
            >
              取消预约
            </el-button>
            <el-button
              v-else-if="paidCancelEligibility.status === 'processing'"
              type="warning"
              plain
              size="large"
              loading
              disabled
            >
              取消处理中
            </el-button>
          </div>
        </section>

        <section
          v-else-if="order.orderStatus === 'CLOSED' || (isOrderRefunded && booking?.bookingStatus === 'CANCELLED')"
          class="action-bar-card is-secondary"
        >
          <span class="closed-action-tip">需要重新安排运动时间？前往场馆选择新的空闲时段。</span>
          <el-button type="primary" @click="goToVenue">重新预约该场馆</el-button>
        </section>

        <!-- 6. 底部弱化辅助信息（仅保留供客服核对的订单编号与下单时间） -->
        <footer class="order-footnote">
          <div class="footnote-item">
            <span>订单编号：</span>
            <span class="mono-text">{{ order.orderNo }}</span>
            <button type="button" class="copy-btn" @click="copyOrderNo">
              <el-icon><CopyDocument /></el-icon>
              <span>复制</span>
            </button>
          </div>
          <div class="footnote-item">
            <span>下单时间：</span>
            <span class="mono-text">{{ formatUtcDateTimeInZone(order.createdAt, order.venueZoneId) }}</span>
          </div>
        </footer>
      </template>
    </div>
  </div>
</template>

<style scoped>
.order-detail-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
  max-width: 860px;
  margin: 0 auto;
}

.top-nav-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}

.back-btn {
  padding: 0;
  font-size: 14px;
  font-weight: 500;
}

.nav-right-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.order-content-wrap {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-height: 240px;
}

.empty-card {
  padding: 40px 24px;
}

/* ===== 顶部状态英雄条 ===== */
.status-hero {
  border-radius: var(--svp-radius-lg);
  padding: 22px 26px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  flex-wrap: wrap;
}

.status-hero.is-pending {
  background: linear-gradient(120deg, #fff5ee 0%, #fffaf6 100%);
  border: 1px solid var(--svp-energy-border);
}

.status-hero.is-confirming {
  background: linear-gradient(120deg, #fff8eb 0%, #fffdf8 100%);
  border: 1px solid #fde2b8;
}

.status-hero.is-confirmed {
  background: linear-gradient(120deg, #e8faf3 0%, #f5fdf9 100%);
  border: 1px solid var(--svp-primary-border);
}

.status-hero.is-closed {
  background: var(--svp-bg-card);
  border: 1px solid var(--svp-border);
}

.hero-left {
  display: flex;
  align-items: flex-start;
  gap: 14px;
  flex: 1;
  min-width: 240px;
}

.hero-icon-badge {
  width: 44px;
  height: 44px;
  border-radius: 999px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 22px;
  flex-shrink: 0;
}

.is-pending .hero-icon-badge {
  background: var(--svp-energy);
  color: #ffffff;
}

.is-confirming .hero-icon-badge {
  background: var(--svp-warning);
  color: #ffffff;
}

.is-confirmed .hero-icon-badge {
  background: var(--svp-primary);
  color: #ffffff;
}

.is-closed .hero-icon-badge {
  background: var(--svp-bg-subtle);
  color: var(--svp-text-muted);
}

.hero-copy {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.hero-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.hero-title {
  margin: 0;
  font-size: 20px;
  font-weight: 700;
  color: var(--svp-ink);
}

.hero-subtitle {
  margin: 0;
  font-size: 13.5px;
  color: var(--svp-text-secondary);
  line-height: 1.55;
}

.countdown-box,
.hero-amount-box {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
  flex-shrink: 0;
}

.countdown-label {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.countdown-clock {
  font-size: 26px;
  font-weight: 800;
  color: var(--svp-energy);
  line-height: 1.1;
}

.hero-amount {
  font-size: 24px;
  font-weight: 800;
  color: var(--svp-ink);
}

/* ===== 场馆摘要卡 ===== */
.venue-summary-card {
  padding: 20px 24px;
  display: flex;
  align-items: center;
  gap: 18px;
  flex-wrap: wrap;
}

.summary-thumb {
  width: 112px;
  height: 82px;
  border-radius: var(--svp-radius-md);
  object-fit: cover;
  flex-shrink: 0;
}

.summary-main {
  flex: 1;
  min-width: 240px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.summary-tags {
  display: flex;
  align-items: center;
  gap: 8px;
}

.sport-pill {
  font-size: 11.5px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: var(--svp-radius-sm);
  background: var(--svp-bg-subtle);
  color: var(--svp-text-secondary);
}

.summary-venue-name {
  margin: 0;
  font-size: 18px;
  font-weight: 700;
  color: var(--svp-ink);
  cursor: pointer;
}

.summary-venue-name:hover {
  color: var(--svp-primary-hover);
}

.summary-meta-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 18px;
}

.meta-item {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}

.meta-label {
  color: var(--svp-text-muted);
}

.meta-val {
  color: var(--svp-ink);
  font-weight: 600;
}

/* ===== 费用明细与支付摘要 ===== */
.detail-section {
  padding: 20px 24px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.section-title {
  margin: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15.5px;
  font-weight: 700;
  color: var(--svp-ink);
}

.section-tip {
  font-size: 12.5px;
  color: var(--svp-text-muted);
}

.slot-fee-list {
  display: flex;
  flex-direction: column;
}

.slot-fee-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 0;
  border-bottom: 1px solid var(--svp-border);
}

.slot-time-cell {
  display: flex;
  align-items: center;
  gap: 12px;
}

.slot-date-text {
  font-size: 13px;
  color: var(--svp-text-muted);
}

.slot-range-text {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--svp-ink);
}

.slot-price-cell {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--svp-ink);
}

.slot-total-row {
  padding-top: 14px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 14px;
  color: var(--svp-text-secondary);
}

.total-price {
  font-size: 20px;
  font-weight: 800;
  color: var(--svp-ink);
}

.payment-summary-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
  padding: 14px 16px;
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-subtle);
}

.pay-kv {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.pay-kv span {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.pay-kv strong {
  font-size: 14px;
  color: var(--svp-ink);
}

.pay-ok {
  color: var(--svp-success) !important;
}

/* ===== 操作栏 ===== */
.action-bar-card {
  background: var(--svp-ink);
  color: #ffffff;
  border-radius: var(--svp-radius-lg);
  padding: 18px 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  box-shadow: var(--svp-shadow-md);
}

.action-bar-card.is-secondary {
  background: var(--svp-bg-card);
  color: var(--svp-text-secondary);
  border: 1px solid var(--svp-border);
  box-shadow: var(--svp-shadow-xs);
}

.action-bar-left {
  display: flex;
  align-items: baseline;
  gap: 10px;
}

.pay-hint-label {
  font-size: 13px;
  color: rgba(248, 250, 252, 0.78);
}

.pay-hint-amount {
  font-size: 24px;
  font-weight: 800;
  color: #ffffff;
}

.action-bar-buttons {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.closed-action-tip {
  font-size: 13.5px;
}

.cancel-policy-card {
  padding: 18px 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.cancel-policy-main {
  flex: 1;
  min-width: 240px;
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.cancel-policy-head {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.cancel-policy-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--svp-ink);
}

.refund-estimate {
  font-size: 13px;
  font-weight: 600;
  color: var(--svp-primary-hover);
  background: var(--svp-primary-soft);
  padding: 2px 10px;
  border-radius: 999px;
}

.cancel-policy-desc {
  margin: 0;
  font-size: 13px;
  color: var(--svp-text-secondary);
  line-height: 1.5;
}

.cancel-policy-actions {
  flex-shrink: 0;
}

/* ===== 弱化辅助注脚 ===== */
.order-footnote {
  padding: 8px 4px 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  font-size: 12px;
  color: var(--svp-text-muted);
}

.footnote-item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.copy-btn {
  border: 0;
  background: transparent;
  color: var(--svp-primary-hover);
  font-family: inherit;
  font-size: 12px;
  display: inline-flex;
  align-items: center;
  gap: 3px;
  cursor: pointer;
  padding: 0 4px;
}

@media (max-width: 640px) {
  .payment-summary-grid {
    grid-template-columns: 1fr;
  }

  .summary-thumb {
    width: 100%;
    height: 150px;
  }
}
</style>

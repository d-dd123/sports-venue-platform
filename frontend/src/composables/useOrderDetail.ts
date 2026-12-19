import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { bookingApi } from '@/api/booking';
import { orderApi } from '@/api/order';
import type { AuditTimelineItem } from '@/components/v2/AuditTimeline.vue';
import { useAppToast } from '@/domain/portalTheme';
import {
  ORDER_CLOSE_REASON_TEXT,
  PAYMENT_FAILURE_CODE_LABEL,
  PAYMENT_STATUS_SPEC,
  REFUND_CHANNEL_SPEC_LABEL,
  REFUND_STATUS_SPEC,
  resolveOrderCompositeStatusSpec,
} from '@/domain/statusRegistry';
import { isApiRequestError } from '@/types/api';
import {
  formatUtcDateTimeInZone,
  type BookingDetail,
  type BookingStatus,
} from '@/types/booking';
import type { OrderDetail } from '@/types/order';
import { formatCountdown, formatCurrency } from '@/utils/formatters';

const CLOSED_BOOKING_STATUSES: ReadonlySet<BookingStatus> = new Set([
  'CANCELLED',
  'EXPIRED',
  'CREATE_FAILED',
]);

export function useOrderDetail() {
  const route = useRoute();
  const router = useRouter();
  const toast = useAppToast();

  const orderId = computed(() => String(route.params.orderId || ''));
  const loading = ref(false);
  const loadingBooking = ref(false);
  const syncingBooking = ref(false);
  const payingOrder = ref(false);
  const cancellingOrder = ref(false);
  const cancellingPaidBooking = ref(false);

  const errorMessage = ref('');
  const bookingError = ref('');
  const order = ref<OrderDetail | null>(null);
  const booking = ref<BookingDetail | null>(null);
  const nowMs = ref(Date.now());

  // Controlled confirmation modal states (replaces ElMessageBox)
  const payConfirmOpen = ref(false);
  const cancelOrderConfirmOpen = ref(false);
  const cancelPaidBookingConfirmOpen = ref(false);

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

  const remainingMs = computed(() => {
    if (!order.value || order.value.orderStatus !== 'PENDING_PAYMENT') return 0;
    const deadlineMs = new Date(order.value.paymentDeadline).getTime();
    if (Number.isNaN(deadlineMs)) return 0;
    return Math.max(0, deadlineMs - nowMs.value);
  });

  const remainingSeconds = computed(() => Math.floor(remainingMs.value / 1000));
  const countdownText = computed(() => formatCountdown(remainingMs.value));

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
    if (bookingFirst) return bookingFirst;
    return order.value?.priceSnapshots?.[0]?.slotStartAtUtc ?? null;
  });

  const cancelDeadlineUtc = computed(() => {
    if (booking.value?.cancelDeadlineAt) return booking.value.cancelDeadlineAt;
    if (!earliestSlotStartUtc.value) return null;
    const startMs = new Date(earliestSlotStartUtc.value).getTime();
    if (Number.isNaN(startMs)) return null;
    return new Date(startMs - 2 * 3600 * 1000).toISOString();
  });

  const compositeOrderSpec = computed(() => {
    if (!order.value) return null;
    return resolveOrderCompositeStatusSpec(
      order.value.orderStatus,
      order.value.closeReason,
      order.value.refundStatus,
    );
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
      : '—';

    if (isOrderRefunded.value && booking.value?.bookingStatus === 'CANCELLED') {
      return { visible: false, status: 'refunded', reason: '', deadlineText };
    }
    if (isPostPayCancelConverging.value || order.value.refundStatus === 'REFUNDING') {
      return {
        visible: true,
        status: 'processing',
        reason: '正在办理取消预约与原路全额退款，完成后将自动释放所占场地时段。',
        deadlineText,
      };
    }
    if (bookingError.value) {
      return {
        visible: true,
        status: 'ineligible',
        reason: '暂未同步到关联预约状态，请先刷新预约状态以核验是否支持免费取消。',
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
        reason: `距离预约开始不足 2 小时（已超过免费取消截止时间 ${deadlineText}），不支持主动取消。`,
        deadlineText,
      };
    }
    return {
      visible: true,
      status: 'eligible',
      reason: `可在 ${deadlineText} 前免费整笔取消，全额退款将按原支付渠道退回。`,
      deadlineText,
    };
  });

  const heroState = computed<{
    tone: 'pending' | 'confirming' | 'confirmed' | 'danger' | 'closed';
    title: string;
    subtitle: string;
  }>(() => {
    if (!order.value) return { tone: 'closed', title: '', subtitle: '' };

    if (order.value.orderStatus === 'PAID') {
      if (order.value.refundStatus === 'FAILED') {
        return {
          tone: 'danger',
          title: '退款处理异常',
          subtitle: '订单已支付但最近一次退款未能完成，请查看下方交易流水或刷新最新状态。',
        };
      }
      if (isOrderRefunded.value && booking.value?.bookingStatus === 'CANCELLED') {
        return {
          tone: 'closed',
          title: '预约已取消并全额退款',
          subtitle: `全额退款 ${formatCurrency(order.value.refundedAmount ?? order.value.totalAmount)} 已退回原支付渠道，所占场地时段已释放。`,
        };
      }
      if (isPostPayCancelConverging.value || order.value.refundStatus === 'REFUNDING') {
        return {
          tone: 'confirming',
          title: '取消退款处理中',
          subtitle: '正在同步取消预约与原路全额退款结果，请稍候查看最终状态。',
        };
      }
      if (bookingError.value) {
        return {
          tone: 'confirming',
          title: '订单已支付，预约状态待同步',
          subtitle: '您的付款已完成，但读取关联预约状态时暂时失败，请点击“重试同步”核实场地确认结果。',
        };
      }
      if (booking.value?.bookingStatus === 'CONFIRMED') {
        return {
          tone: 'confirmed',
          title: '预约已确认',
          subtitle: '已为您正式锁定场地时段，请按预约日期与时间前往场馆开练。',
        };
      }
      return {
        tone: 'confirming',
        title: '支付成功，正在确认场地',
        subtitle: syncingBooking.value
          ? '已收到付款，正在自动为您同步最终预约确认状态…'
          : '已收到付款，正在同步场馆占片状态，可点击右上角刷新查看最新进度。',
      };
    }

    if (order.value.orderStatus === 'CLOSED') {
      if (order.value.closeReason === 'USER_CANCEL') {
        return {
          tone: 'closed',
          title: '订单已取消',
          subtitle: isBookingClosed.value
            ? '您已主动取消本次预约，所选场地时段已重新释放。'
            : '您已取消本次订单，正在释放所选场地时段。',
        };
      }
      return {
        tone: 'closed',
        title: '订单已超时关闭',
        subtitle: isBookingClosed.value
          ? '超过 15 分钟未完成支付，订单已自动关闭并释放场地，如需运动请重新选场。'
          : '订单已超时关闭，正在同步释放所选场地时段。',
      };
    }

    if (remainingSeconds.value <= 0) {
      return {
        tone: 'pending',
        title: '支付截止时间已到',
        subtitle: '订单即将自动超时关闭，请稍候或点击刷新确认最终状态。',
      };
    }

    return {
      tone: 'pending',
      title: '等待完成支付',
      subtitle: `已为您临时锁定场地，请在 ${formatUtcDateTimeInZone(order.value.paymentDeadline, order.value.venueZoneId)} 前完成支付。`,
    };
  });

  // Real chronological audit timeline built strictly from backend fields (createdAt, payments[], paidAt, refunds[], closedAt)
  const timelineItems = computed<AuditTimelineItem[]>(() => {
    const current = order.value;
    if (!current) return [];
    const zoneId = current.venueZoneId;
    const entries: Array<{ sortMs: number; item: AuditTimelineItem }> = [];

    const toMs = (iso?: string | null) => {
      if (!iso) return 0;
      const t = new Date(iso).getTime();
      return Number.isNaN(t) ? 0 : t;
    };

    entries.push({
      sortMs: toMs(current.createdAt),
      item: {
        id: `created-${current.orderId}`,
        title: '创建预约订单',
        timestamp: formatUtcDateTimeInZone(current.createdAt, zoneId),
        tone: 'info',
        description: `已锁定 ${current.slotCount} 个整点时段，订单总额 ${formatCurrency(current.totalAmount)}`,
        meta: [{ label: '订单编号', value: current.orderNo, mono: true }],
      },
    });

    for (const pay of current.payments ?? []) {
      const spec = PAYMENT_STATUS_SPEC[pay.paymentStatus];
      const failureLabel = pay.failureCode
        ? PAYMENT_FAILURE_CODE_LABEL[pay.failureCode] ?? pay.failureCode
        : '';
      entries.push({
        sortMs: toMs(pay.completedAt || pay.requestedAt),
        item: {
          id: `pay-${pay.paymentId}`,
          title: pay.paymentStatus === 'SUCCEEDED' ? '模拟支付完成' : '支付尝试记录',
          timestamp: formatUtcDateTimeInZone(pay.completedAt || pay.requestedAt, zoneId),
          tone: spec?.tone ?? 'neutral',
          statusLabel: spec?.label,
          description: failureLabel
            ? `交易金额 ${formatCurrency(pay.amount)}；说明：${failureLabel}`
            : `交易金额 ${formatCurrency(pay.amount)}`,
          meta: [{ label: '支付流水', value: pay.paymentId, mono: true }],
        },
      });
    }

    if (current.paidAt && (current.payments?.length ?? 0) === 0) {
      entries.push({
        sortMs: toMs(current.paidAt),
        item: {
          id: `paid-${current.orderId}`,
          title: '订单支付成功',
          timestamp: formatUtcDateTimeInZone(current.paidAt, zoneId),
          tone: 'success',
          statusLabel: '支付成功',
          description: `实付金额 ${formatCurrency(current.totalAmount)}`,
        },
      });
    }

    for (const refund of current.refunds ?? []) {
      const spec = REFUND_STATUS_SPEC[refund.refundStatus];
      const channelText =
        REFUND_CHANNEL_SPEC_LABEL[refund.refundChannel] ?? refund.refundChannel;
      const reasonDetail = refund.failureCode || refund.reason || '';
      entries.push({
        sortMs: toMs(refund.completedAt || refund.requestedAt),
        item: {
          id: `refund-${refund.refundId}`,
          title: refund.refundStatus === 'SUCCEEDED' ? '全额退款到账' : '退款执行失败',
          timestamp: formatUtcDateTimeInZone(refund.completedAt || refund.requestedAt, zoneId),
          tone: spec?.tone ?? 'neutral',
          statusLabel: spec?.label,
          description: reasonDetail
            ? `${channelText} · ${formatCurrency(refund.amount)}；${reasonDetail}`
            : `${channelText} · ${formatCurrency(refund.amount)}`,
          meta: [{ label: '退款单号', value: refund.refundNo, mono: true }],
        },
      });
    }

    if (current.orderStatus === 'CLOSED' && current.closedAt) {
      entries.push({
        sortMs: toMs(current.closedAt),
        item: {
          id: `closed-${current.orderId}`,
          title: '订单已关闭',
          timestamp: formatUtcDateTimeInZone(current.closedAt, zoneId),
          tone: 'neutral',
          description: current.closeReason
            ? ORDER_CLOSE_REASON_TEXT[current.closeReason] ?? current.closeReason
            : '订单已关闭',
        },
      });
    }

    return entries
      .sort((a, b) => a.sortMs - b.sortMs)
      .map((entry) => entry.item);
  });

  function generateActionIdempotencyKey(prefix: 'pay' | 'cancel' | 'bk-cancel'): string {
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
      return `${prefix}-${crypto.randomUUID()}`;
    }
    return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 12)}`;
  }

  function resolvePayKey(id: string): string {
    if (cachedPayKeyOrderId !== id || !cachedPayIdempotencyKey) {
      cachedPayKeyOrderId = id;
      cachedPayIdempotencyKey = generateActionIdempotencyKey('pay');
    }
    return cachedPayIdempotencyKey;
  }

  function resolveCancelKey(id: string): string {
    if (cachedCancelKeyOrderId !== id || !cachedCancelIdempotencyKey) {
      cachedCancelKeyOrderId = id;
      cachedCancelIdempotencyKey = generateActionIdempotencyKey('cancel');
    }
    return cachedCancelIdempotencyKey;
  }

  function resolvePostPayCancelKey(id: string): string {
    if (cachedPostPayCancelKeyBookingId !== id || !cachedPostPayCancelIdempotencyKey) {
      cachedPostPayCancelKeyBookingId = id;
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
    if (!order.value || !booking.value) return false;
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
    if (!order.value || order.value.orderStatus !== 'PENDING_PAYMENT' || attempt >= 5) return;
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
    if (!shouldSyncBooking() || !order.value || attempt >= 16) return;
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
          // 忽略单次静默刷新失败，等待下次轮询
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
          toast.success('预约已取消，全额退款已退回原渠道');
          return;
        }
        if (
          expectingPostPayCancel &&
          booking.value?.bookingStatus === 'CONFIRMED' &&
          order.value.refundStatus !== 'REFUNDED'
        ) {
          syncingBooking.value = false;
          toast.warning('取消未完成，预约保持已确认状态');
          return;
        }
        if (!expectingPostPayCancel && booking.value?.bookingStatus === 'CONFIRMED') {
          syncingBooking.value = false;
          toast.success('预约已确认生效');
          return;
        }
      }
      if (targetOrderStatus === 'CLOSED' && isBookingClosed.value) {
        syncingBooking.value = false;
        toast.info('订单已关闭，场地已释放');
        return;
      }
      startBookingSyncPolling(attempt + 1);
    }, 1500);
  }

  async function loadBookingDetail(bookingId: string): Promise<void> {
    if (!bookingId) {
      booking.value = null;
      bookingError.value = '';
      return;
    }
    loadingBooking.value = true;
    bookingError.value = '';
    try {
      booking.value = await bookingApi.getBookingDetail(bookingId);
    } catch (error) {
      // 修复 D-06：严禁静默吞错，显式暴露预约同步异常供用户重试
      bookingError.value = isApiRequestError(error)
        ? error.message
        : '暂时无法获取关联预约状态，请稍后重试';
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
    if (!orderId.value) return;
    if (!silent) loading.value = true;
    errorMessage.value = '';
    try {
      order.value = await orderApi.getMyOrderDetail(orderId.value);
      await syncOrderAndBookingAfterLoad();
    } catch (error) {
      if (!silent) {
        order.value = null;
        booking.value = null;
        bookingError.value = '';
        clearAllTimers();
        errorMessage.value = isApiRequestError(error)
          ? error.message
          : '加载订单详情失败，请稍后重试';
      }
    } finally {
      if (!silent) loading.value = false;
    }
  }

  async function retryBookingSync(): Promise<void> {
    if (!order.value) return;
    await loadBookingDetail(order.value.bookingId);
    if (shouldSyncBooking()) {
      startBookingSyncPolling();
    }
  }

  async function executePayOrder(): Promise<void> {
    if (!order.value || payingOrder.value || cancellingOrder.value || remainingSeconds.value <= 0) {
      return;
    }
    const currentOrder = order.value;
    const key = resolvePayKey(currentOrder.orderId);
    payingOrder.value = true;
    try {
      await orderApi.payOrder(currentOrder.orderId, { amount: currentOrder.totalAmount }, key);
      cachedPayIdempotencyKey = '';
      payConfirmOpen.value = false;
      toast.success('支付成功，正在同步场地确认状态');
      await refreshOrderAndBooking(true);
    } catch (error) {
      const msg = isApiRequestError(error) ? error.message : '支付未能完成，请稍后重试';
      if (isApiRequestError(error) && error.status === 409) {
        cachedPayIdempotencyKey = '';
        payConfirmOpen.value = false;
        toast.warning(msg);
        await refreshOrderAndBooking(true);
      } else {
        toast.error(msg);
      }
    } finally {
      payingOrder.value = false;
    }
  }

  async function executeCancelOrder(): Promise<void> {
    if (!order.value || cancellingOrder.value || payingOrder.value || remainingSeconds.value <= 0) {
      return;
    }
    const currentOrder = order.value;
    const key = resolveCancelKey(currentOrder.orderId);
    cancellingOrder.value = true;
    try {
      order.value = await orderApi.cancelOrder(currentOrder.orderId, key);
      cachedCancelIdempotencyKey = '';
      cancelOrderConfirmOpen.value = false;
      toast.success('订单已取消，所选场地时段已释放');
      await syncOrderAndBookingAfterLoad();
    } catch (error) {
      const msg = isApiRequestError(error) ? error.message : '取消订单失败，请稍后重试';
      if (isApiRequestError(error) && error.status === 409) {
        cachedCancelIdempotencyKey = '';
        cancelOrderConfirmOpen.value = false;
        toast.warning(msg);
        await refreshOrderAndBooking(true);
      } else {
        toast.error(msg);
      }
    } finally {
      cancellingOrder.value = false;
    }
  }

  async function executeCancelPaidBooking(): Promise<void> {
    if (
      !order.value ||
      !booking.value ||
      cancellingPaidBooking.value ||
      paidCancelEligibility.value.status !== 'eligible'
    ) {
      return;
    }
    const currentBooking = booking.value;
    const key = resolvePostPayCancelKey(currentBooking.bookingId);
    cancellingPaidBooking.value = true;
    try {
      const outcome = await bookingApi.cancelBooking(currentBooking.bookingId, key);
      cachedPostPayCancelIdempotencyKey = '';
      cancelPaidBookingConfirmOpen.value = false;
      if (outcome.pendingConvergence) {
        toast.info(outcome.message || '取消预约处理中，退款结果同步完成后将释放场地');
      } else {
        toast.success(outcome.message || '预约已取消，全额退款已原路退回');
      }
      await refreshOrderAndBooking(true);
    } catch (error) {
      const msg = isApiRequestError(error) ? error.message : '取消预约失败，请稍后重试';
      if (isApiRequestError(error) && error.status === 409) {
        cachedPostPayCancelIdempotencyKey = '';
        cancelPaidBookingConfirmOpen.value = false;
        toast.warning(msg);
        await refreshOrderAndBooking(true);
      } else {
        toast.error(msg);
      }
    } finally {
      cancellingPaidBooking.value = false;
    }
  }

  async function copyOrderNo(): Promise<void> {
    const no = order.value?.orderNo;
    if (!no) return;
    try {
      await navigator.clipboard.writeText(no);
      toast.success('已复制订单编号');
    } catch {
      toast.warning('当前浏览器环境未授权剪贴板写入');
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
      bookingError.value = '';
      void refreshOrderAndBooking();
    },
  );

  onMounted(() => {
    void refreshOrderAndBooking();
  });

  onBeforeUnmount(() => {
    clearAllTimers();
  });

  return {
    loading,
    loadingBooking,
    syncingBooking,
    payingOrder,
    cancellingOrder,
    cancellingPaidBooking,
    errorMessage,
    bookingError,
    order,
    booking,
    remainingSeconds,
    countdownText,
    isOrderRefunded,
    isPostPayCancelConverging,
    primaryRefundRecord,
    compositeOrderSpec,
    paidCancelEligibility,
    heroState,
    timelineItems,
    payConfirmOpen,
    cancelOrderConfirmOpen,
    cancelPaidBookingConfirmOpen,
    refreshOrderAndBooking,
    retryBookingSync,
    executePayOrder,
    executeCancelOrder,
    executeCancelPaidBooking,
    copyOrderNo,
    goToOrders,
    goToBookings,
    goToVenue,
  };
}

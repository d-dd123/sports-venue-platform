import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { bookingApi } from '@/api/booking';
import { isApiRequestError } from '@/types/api';
import type { BookingDetail, BookingStatus, BookingSummary } from '@/types/booking';

export const BOOKING_FILTER_TABS: Array<{ key: BookingStatus | ''; label: string }> = [
  { key: '', label: '全部预约' },
  { key: 'PENDING_PAYMENT', label: '待支付' },
  { key: 'CONFIRMED', label: '已确认' },
  { key: 'ORDER_PENDING', label: '订单确认中' },
  { key: 'CONFIRMING', label: '场地确认中' },
  { key: 'CANCEL_PENDING', label: '取消退款中' },
  { key: 'CANCELLED', label: '已取消' },
  { key: 'EXPIRED', label: '已过期' },
];

export function useMyBookings() {
  const router = useRouter();

  const loading = ref(false);
  const errorMessage = ref('');
  const items = ref<BookingSummary[]>([]);
  const page = ref(1);
  const pageSize = ref(12);
  const total = ref(0);
  const statusFilter = ref<BookingStatus | ''>('');

  const drawerOpen = ref(false);
  const activeDetailId = ref('');
  const loadingDetail = ref(false);
  const detailError = ref('');
  const currentDetail = ref<BookingDetail | null>(null);

  const nowMs = ref(Date.now());
  let tickTimer: ReturnType<typeof setInterval> | null = null;

  const hasPendingTimer = computed(() =>
    items.value.some((item) => item.bookingStatus === 'PENDING_PAYMENT' && item.holdExpiresAt) ||
    Boolean(
      currentDetail.value?.bookingStatus === 'PENDING_PAYMENT' &&
        currentDetail.value.holdExpiresAt,
    ),
  );

  function getRemainingMs(deadlineIso?: string | null): number {
    if (!deadlineIso) return 0;
    const ms = new Date(deadlineIso).getTime();
    if (Number.isNaN(ms)) return 0;
    return Math.max(0, ms - nowMs.value);
  }

  async function fetchBookings(): Promise<void> {
    loading.value = true;
    errorMessage.value = '';
    try {
      const result = await bookingApi.listMyBookings({
        page: page.value,
        pageSize: pageSize.value,
        status: statusFilter.value,
      });
      items.value = result.items;
      total.value = result.total;
      page.value = result.page;
      pageSize.value = result.pageSize;
    } catch (error) {
      errorMessage.value = isApiRequestError(error)
        ? error.message
        : '加载预约记录失败，请稍后重试';
    } finally {
      loading.value = false;
    }
  }

  function handleSelectStatus(nextStatus: string): void {
    const normalized = nextStatus as BookingStatus | '';
    if (statusFilter.value === normalized) return;
    statusFilter.value = normalized;
    page.value = 1;
    void fetchBookings();
  }

  function handlePaginationChange(payload: { page: number; pageSize: number }): void {
    page.value = payload.page;
    pageSize.value = payload.pageSize;
    void fetchBookings();
  }

  async function loadBookingDetail(bookingId: string): Promise<void> {
    activeDetailId.value = bookingId;
    loadingDetail.value = true;
    detailError.value = '';
    try {
      currentDetail.value = await bookingApi.getBookingDetail(bookingId);
    } catch (error) {
      currentDetail.value = null;
      detailError.value = isApiRequestError(error)
        ? error.message
        : '加载预约明细失败，请重试';
    } finally {
      loadingDetail.value = false;
    }
  }

  async function openBookingDetail(bookingId: string): Promise<void> {
    drawerOpen.value = true;
    await loadBookingDetail(bookingId);
  }

  function retryBookingDetail(): void {
    if (activeDetailId.value) {
      void loadBookingDetail(activeDetailId.value);
    }
  }

  function goToOrder(orderId: string): void {
    drawerOpen.value = false;
    void router.push({ name: 'order-detail', params: { orderId } });
  }

  function goToVenue(venueId: string): void {
    drawerOpen.value = false;
    void router.push({ name: 'venue-detail', params: { venueId } });
  }

  function goToVenues(): void {
    void router.push({ name: 'venues' });
  }

  onMounted(() => {
    void fetchBookings();
    tickTimer = setInterval(() => {
      if (hasPendingTimer.value) {
        nowMs.value = Date.now();
      }
    }, 1000);
  });

  onBeforeUnmount(() => {
    if (tickTimer) {
      clearInterval(tickTimer);
      tickTimer = null;
    }
  });

  return {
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
  };
}

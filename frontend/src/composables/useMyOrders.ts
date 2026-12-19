import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { orderApi } from '@/api/order';
import { isApiRequestError } from '@/types/api';
import type { OrderStatus, OrderSummary } from '@/types/order';

export const ORDER_FILTER_TABS: Array<{ key: OrderStatus | ''; label: string }> = [
  { key: '', label: '全部订单' },
  { key: 'PENDING_PAYMENT', label: '待支付' },
  { key: 'PAID', label: '已支付 / 退款' },
  { key: 'CLOSED', label: '已关闭 / 已取消' },
];

export function useMyOrders() {
  const router = useRouter();

  const loading = ref(false);
  const errorMessage = ref('');
  const items = ref<OrderSummary[]>([]);
  const page = ref(1);
  const pageSize = ref(12);
  const total = ref(0);
  const statusFilter = ref<OrderStatus | ''>('');

  const nowMs = ref(Date.now());
  let tickTimer: ReturnType<typeof setInterval> | null = null;

  const hasPendingTimer = computed(() =>
    items.value.some((item) => item.orderStatus === 'PENDING_PAYMENT' && item.paymentDeadline),
  );

  function getRemainingMs(deadlineIso?: string | null): number {
    if (!deadlineIso) return 0;
    const ms = new Date(deadlineIso).getTime();
    if (Number.isNaN(ms)) return 0;
    return Math.max(0, ms - nowMs.value);
  }

  async function fetchOrders(): Promise<void> {
    loading.value = true;
    errorMessage.value = '';
    try {
      const result = await orderApi.listMyOrders({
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
        : '加载订单列表失败，请稍后重试';
    } finally {
      loading.value = false;
    }
  }

  function handleSelectStatus(nextStatus: string): void {
    const normalized = nextStatus as OrderStatus | '';
    if (statusFilter.value === normalized) return;
    statusFilter.value = normalized;
    page.value = 1;
    void fetchOrders();
  }

  function handlePaginationChange(payload: { page: number; pageSize: number }): void {
    page.value = payload.page;
    pageSize.value = payload.pageSize;
    void fetchOrders();
  }

  function goToOrderDetail(orderId: string): void {
    void router.push({ name: 'order-detail', params: { orderId } });
  }

  function goToVenue(venueId: string): void {
    void router.push({ name: 'venue-detail', params: { venueId } });
  }

  function goToVenues(): void {
    void router.push({ name: 'venues' });
  }

  onMounted(() => {
    void fetchOrders();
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
    getRemainingMs,
    fetchOrders,
    handleSelectStatus,
    handlePaginationChange,
    goToOrderDetail,
    goToVenue,
    goToVenues,
  };
}

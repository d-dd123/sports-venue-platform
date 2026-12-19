import { computed, onMounted, reactive, ref } from 'vue';
import { orderApi } from '@/api/order';
import { isApiRequestError } from '@/types/api';
import type { OrderDetail, OrderStatus, OrderSummary } from '@/types/order';
import type { SelectOption } from '@/components/ui';

export const ADMIN_ORDER_STATUS_OPTIONS: SelectOption<OrderStatus | ''>[] = [
  { label: '全部状态', value: '' },
  { label: '待支付', value: 'PENDING_PAYMENT' },
  { label: '已支付', value: 'PAID' },
  { label: '已关闭', value: 'CLOSED' },
];

export function useAdminOrders() {
  const loading = ref(false);
  const loadError = ref('');
  const items = ref<OrderSummary[]>([]);
  const page = ref(1);
  const pageSize = ref(20);
  const total = ref(0);

  const filters = reactive<{
    orderNo: string;
    status: OrderStatus | '';
    userId: string;
    merchantId: string;
    venueId: string;
    businessDate: string;
  }>({
    orderNo: '',
    status: '',
    userId: '',
    merchantId: '',
    venueId: '',
    businessDate: '',
  });

  // Detail drawer state
  const drawerOpen = ref(false);
  const loadingDetail = ref(false);
  const detailError = ref('');
  const activeOrderId = ref('');
  const currentDetail = ref<OrderDetail | null>(null);

  const advancedFilterCount = computed(() => {
    let count = 0;
    if (filters.userId.trim()) count += 1;
    if (filters.merchantId.trim()) count += 1;
    if (filters.venueId.trim()) count += 1;
    return count;
  });

  const hasActiveFilters = computed(() =>
    Boolean(
      filters.orderNo.trim() ||
        filters.status ||
        filters.businessDate ||
        advancedFilterCount.value > 0,
    ),
  );

  async function fetchOrders(): Promise<void> {
    loading.value = true;
    loadError.value = '';
    try {
      const result = await orderApi.listAdminOrders({
        page: page.value,
        pageSize: pageSize.value,
        orderNo: filters.orderNo.trim() || undefined,
        status: filters.status || undefined,
        userId: filters.userId.trim() || undefined,
        merchantId: filters.merchantId.trim() || undefined,
        venueId: filters.venueId.trim() || undefined,
        businessDate: filters.businessDate || undefined,
      });
      items.value = result.items;
      total.value = result.total;
      page.value = result.page;
      pageSize.value = result.pageSize;
    } catch (error) {
      loadError.value = isApiRequestError(error)
        ? error.message
        : '加载全平台订单列表失败，请重试';
    } finally {
      loading.value = false;
    }
  }

  function handleSearch(): void {
    page.value = 1;
    void fetchOrders();
  }

  function handleReset(): void {
    filters.orderNo = '';
    filters.status = '';
    filters.userId = '';
    filters.merchantId = '';
    filters.venueId = '';
    filters.businessDate = '';
    page.value = 1;
    void fetchOrders();
  }

  function handlePageChange(payload: { page: number; pageSize: number }): void {
    page.value = payload.page;
    pageSize.value = payload.pageSize;
    void fetchOrders();
  }

  async function fetchDetail(orderId: string): Promise<void> {
    loadingDetail.value = true;
    detailError.value = '';
    currentDetail.value = null;
    try {
      currentDetail.value = await orderApi.getAdminOrderDetail(orderId);
    } catch (error) {
      detailError.value = isApiRequestError(error)
        ? error.message
        : '加载订单详情失败，请重试';
    } finally {
      loadingDetail.value = false;
    }
  }

  function openDetail(orderId: string): void {
    activeOrderId.value = orderId;
    drawerOpen.value = true;
    void fetchDetail(orderId);
  }

  function retryDetail(): void {
    if (activeOrderId.value) {
      void fetchDetail(activeOrderId.value);
    }
  }

  onMounted(() => {
    void fetchOrders();
  });

  return {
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
  };
}

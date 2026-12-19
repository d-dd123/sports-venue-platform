import { computed, onMounted, reactive, ref } from 'vue';
import { orderApi } from '@/api/order';
import { venueApi } from '@/api/venue';
import type { SelectOption } from '@/components/ui/AppSelect.vue';
import { isApiRequestError } from '@/types/api';
import type { OrderDetail, OrderStatus, OrderSummary } from '@/types/order';
import type { VenueSummary } from '@/types/venue';
import { formatVenueRegion } from '@/utils/formatters';
import { addDaysToDateStr, getVenueNowParts } from '@/utils/venueBookingView';

export const MERCHANT_ORDER_STATUS_OPTIONS: SelectOption[] = [
  { value: '', label: '全部状态' },
  { value: 'PENDING_PAYMENT', label: '待支付' },
  { value: 'PAID', label: '已支付 / 退款' },
  { value: 'CLOSED', label: '已关闭 / 已取消' },
];

export function useMerchantOrders() {
  const loading = ref(false);
  const errorMessage = ref('');
  const items = ref<OrderSummary[]>([]);
  const page = ref(1);
  const pageSize = ref(20);
  const total = ref(0);

  const loadingVenues = ref(false);
  const venues = ref<VenueSummary[]>([]);

  const filters = reactive<{
    status: OrderStatus | '';
    venueId: string;
    businessDate: string;
  }>({
    status: '',
    venueId: '',
    businessDate: '',
  });

  const drawerOpen = ref(false);
  const activeOrderId = ref('');
  const loadingDetail = ref(false);
  const detailError = ref('');
  const currentDetail = ref<OrderDetail | null>(null);

  const todayStr = computed(() => getVenueNowParts('Asia/Shanghai').dateStr);
  const tomorrowStr = computed(() => addDaysToDateStr(todayStr.value, 1));

  const venueOptions = computed<SelectOption[]>(() => [
    { value: '', label: '全部场馆' },
    ...venues.value.map((v) => ({
      value: v.venueId,
      label: v.venueName,
      description: formatVenueRegion(v.province, v.city, v.district) || v.address,
    })),
  ]);

  const hasActiveFilters = computed(() =>
    Boolean(filters.status || filters.venueId || filters.businessDate),
  );

  async function fetchMerchantVenues(): Promise<void> {
    loadingVenues.value = true;
    try {
      const collected: VenueSummary[] = [];
      let curPage = 1;
      while (curPage <= 10) {
        const res = await venueApi.listMyVenues({ page: curPage, pageSize: 100 });
        collected.push(...res.items);
        if (curPage * res.pageSize >= res.total || res.items.length === 0) break;
        curPage += 1;
      }
      venues.value = collected;
    } catch {
      // 场馆下拉加载失败不阻断订单查询
    } finally {
      loadingVenues.value = false;
    }
  }

  async function fetchOrders(): Promise<void> {
    loading.value = true;
    errorMessage.value = '';
    try {
      const result = await orderApi.listMerchantOrders({
        page: page.value,
        pageSize: pageSize.value,
        status: filters.status,
        venueId: filters.venueId,
        businessDate: filters.businessDate,
      });
      items.value = result.items;
      total.value = result.total;
      page.value = result.page;
      pageSize.value = result.pageSize;
    } catch (error) {
      errorMessage.value = isApiRequestError(error)
        ? error.message
        : '加载商家订单列表失败，请重试';
    } finally {
      loading.value = false;
    }
  }

  function handleSearch(): void {
    page.value = 1;
    void fetchOrders();
  }

  function handleReset(): void {
    filters.status = '';
    filters.venueId = '';
    filters.businessDate = '';
    page.value = 1;
    void fetchOrders();
  }

  function setQuickDate(dateStr: string): void {
    if (filters.businessDate === dateStr) return;
    filters.businessDate = dateStr;
    page.value = 1;
    void fetchOrders();
  }

  function handlePageChange(payload: { page: number; pageSize: number }): void {
    page.value = payload.page;
    pageSize.value = payload.pageSize;
    void fetchOrders();
  }

  async function loadOrderDetail(orderId: string): Promise<void> {
    activeOrderId.value = orderId;
    loadingDetail.value = true;
    detailError.value = '';
    currentDetail.value = null;
    try {
      currentDetail.value = await orderApi.getMerchantOrderDetail(orderId);
    } catch (error) {
      detailError.value = isApiRequestError(error)
        ? error.message
        : '加载订单详情失败，请重试';
    } finally {
      loadingDetail.value = false;
    }
  }

  async function openDetail(orderId: string): Promise<void> {
    drawerOpen.value = true;
    await loadOrderDetail(orderId);
  }

  function retryDetail(): void {
    if (activeOrderId.value) {
      void loadOrderDetail(activeOrderId.value);
    }
  }

  onMounted(() => {
    void Promise.all([fetchMerchantVenues(), fetchOrders()]);
  });

  return {
    loading,
    errorMessage,
    items,
    page,
    pageSize,
    total,
    loadingVenues,
    venueOptions,
    filters,
    todayStr,
    tomorrowStr,
    hasActiveFilters,
    drawerOpen,
    loadingDetail,
    detailError,
    currentDetail,
    fetchOrders,
    handleSearch,
    handleReset,
    setQuickDate,
    handlePageChange,
    openDetail,
    retryDetail,
  };
}

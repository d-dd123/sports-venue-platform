import { computed, ref } from 'vue';
import { appealApi } from '@/api/appeal';
import { orderApi } from '@/api/order';
import { venueApi } from '@/api/venue';
import { useAppToast } from '@/domain/portalTheme';
import { useMerchantStore } from '@/stores/merchant';
import { isApiRequestError } from '@/types/api';
import type { OrderDetail, OrderSummary } from '@/types/order';
import type { VenueStatus, VenueSummary } from '@/types/venue';
import { formatLocalCalendarDateStr } from '@/utils/venueBookingView';

export type MerchantVenueQuickFilter = 'ALL' | 'OPEN' | 'PENDING' | 'FORCED_OFFLINE' | 'OFFLINE';

export function useMerchantDashboard() {
  const merchantStore = useMerchantStore();
  const toast = useAppToast();

  const isMerchantDisabled = computed(() => merchantStore.isDisabled);

  // Venue list state (fetches up to 100 for instant accurate counts + client filter + pagination)
  const loadingVenues = ref(false);
  const venuesError = ref('');
  const allVenues = ref<VenueSummary[]>([]);
  const totalVenuesCount = ref(0);
  const quickFilter = ref<MerchantVenueQuickFilter>('ALL');
  const page = ref(1);
  const pageSize = ref(10);

  // Pending venue appeal tracking (prevents duplicate appeal dialog opens)
  const pendingAppealVenueIds = ref<Set<string>>(new Set());

  // Recent & today merchant orders (strictly real APIs, read-only)
  const loadingOrders = ref(false);
  const ordersError = ref('');
  const recentOrders = ref<OrderSummary[]>([]);
  const totalOrdersCount = ref(0);
  const todayOrdersCount = ref(0);

  // Order detail drawer state
  const orderDrawerOpen = ref(false);
  const orderDetailLoading = ref(false);
  const orderDetailError = ref('');
  const activeOrderDetail = ref<OrderDetail | null>(null);
  const activeOrderId = ref<string>('');

  // Quick venue status mutation state
  const statusConfirmOpen = ref(false);
  const statusTargetVenue = ref<VenueSummary | null>(null);
  const statusNextValue = ref<'OPEN' | 'PAUSED' | 'OFFLINE'>('OPEN');
  const statusUpdating = ref(false);

  const openVenuesCount = computed(
    () => allVenues.value.filter((v) => v.venueStatus === 'OPEN').length,
  );
  const pendingReviewVenuesCount = computed(
    () => allVenues.value.filter((v) => v.reviewStatus === 'PENDING').length,
  );
  const forcedOfflineVenuesCount = computed(
    () => allVenues.value.filter((v) => v.venueStatus === 'FORCED_OFFLINE').length,
  );

  const filteredVenues = computed(() => {
    if (quickFilter.value === 'OPEN') {
      return allVenues.value.filter((v) => v.venueStatus === 'OPEN');
    }
    if (quickFilter.value === 'PENDING') {
      return allVenues.value.filter((v) => v.reviewStatus === 'PENDING');
    }
    if (quickFilter.value === 'FORCED_OFFLINE') {
      return allVenues.value.filter((v) => v.venueStatus === 'FORCED_OFFLINE');
    }
    if (quickFilter.value === 'OFFLINE') {
      return allVenues.value.filter(
        (v) => v.venueStatus === 'OFFLINE' || v.venueStatus === 'PAUSED',
      );
    }
    return allVenues.value;
  });

  const pagedVenues = computed(() => {
    const start = (page.value - 1) * pageSize.value;
    return filteredVenues.value.slice(start, start + pageSize.value);
  });

  const totalPages = computed(() =>
    Math.max(1, Math.ceil(filteredVenues.value.length / pageSize.value)),
  );

  function setQuickFilter(filter: MerchantVenueQuickFilter): void {
    quickFilter.value = filter;
    page.value = 1;
  }

  function hasPendingAppeal(venueId: string): boolean {
    return pendingAppealVenueIds.value.has(venueId);
  }

  function canQuickSwitchStatus(row: VenueSummary): boolean {
    return (
      !isMerchantDisabled.value &&
      row.reviewStatus === 'APPROVED' &&
      row.venueStatus !== 'FORCED_OFFLINE'
    );
  }

  async function fetchVenuesAndAppeals(): Promise<void> {
    loadingVenues.value = true;
    venuesError.value = '';
    try {
      const [venuesRes, appealsRes] = await Promise.allSettled([
        venueApi.listMyVenues({ page: 1, pageSize: 100 }),
        appealApi.listMyAppeals({
          targetType: 'VENUE',
          status: 'PENDING',
          page: 1,
          pageSize: 100,
        }),
      ]);

      if (venuesRes.status === 'rejected') {
        throw venuesRes.reason;
      }
      allVenues.value = venuesRes.value.items;
      totalVenuesCount.value = venuesRes.value.total;

      if (appealsRes.status === 'fulfilled') {
        const set = new Set<string>();
        for (const item of appealsRes.value.items) {
          if (item.venueId) set.add(item.venueId);
        }
        pendingAppealVenueIds.value = set;
      }
    } catch (error) {
      venuesError.value = isApiRequestError(error) ? error.message : '加载名下场馆列表失败，请重试';
    } finally {
      loadingVenues.value = false;
    }
  }

  async function fetchOrdersOverview(): Promise<void> {
    loadingOrders.value = true;
    ordersError.value = '';
    const todayStr = formatLocalCalendarDateStr(new Date());
    try {
      const [recentRes, todayRes] = await Promise.all([
        orderApi.listMerchantOrders({ page: 1, pageSize: 6 }),
        orderApi.listMerchantOrders({ businessDate: todayStr, page: 1, pageSize: 1 }),
      ]);
      recentOrders.value = recentRes.items;
      totalOrdersCount.value = recentRes.total;
      todayOrdersCount.value = todayRes.total;
    } catch (error) {
      ordersError.value = isApiRequestError(error) ? error.message : '加载商家近期订单失败，请重试';
    } finally {
      loadingOrders.value = false;
    }
  }

  async function refreshAll(): Promise<void> {
    await Promise.all([
      merchantStore.fetchMyMerchant(true),
      fetchVenuesAndAppeals(),
      fetchOrdersOverview(),
    ]);
  }

  async function openOrderDetail(orderId: string): Promise<void> {
    activeOrderId.value = orderId;
    activeOrderDetail.value = null;
    orderDetailError.value = '';
    orderDrawerOpen.value = true;
    orderDetailLoading.value = true;
    try {
      activeOrderDetail.value = await orderApi.getMerchantOrderDetail(orderId);
    } catch (error) {
      orderDetailError.value = isApiRequestError(error)
        ? error.message
        : '加载订单详情失败，请稍后重试';
    } finally {
      orderDetailLoading.value = false;
    }
  }

  function retryOrderDetail(): void {
    if (activeOrderId.value) {
      void openOrderDetail(activeOrderId.value);
    }
  }

  function requestVenueStatusSwitch(row: VenueSummary, nextStatus: 'OPEN' | 'PAUSED' | 'OFFLINE'): void {
    if (!canQuickSwitchStatus(row) || row.venueStatus === nextStatus) return;
    statusTargetVenue.value = row;
    statusNextValue.value = nextStatus;
    statusConfirmOpen.value = true;
  }

  async function confirmVenueStatusSwitch(): Promise<void> {
    if (statusUpdating.value || !statusTargetVenue.value) return;
    statusUpdating.value = true;
    try {
      const target = statusTargetVenue.value;
      const next: VenueStatus = statusNextValue.value;
      await venueApi.updateVenueStatus(target.venueId, {
        venueStatus: statusNextValue.value,
      });
      toast.success(
        next === 'OPEN'
          ? `「${target.venueName}」已开启营业`
          : next === 'PAUSED'
            ? `「${target.venueName}」已暂停营业`
            : `「${target.venueName}」已下架`,
      );
      statusConfirmOpen.value = false;
      await fetchVenuesAndAppeals();
    } catch (error) {
      toast.error(isApiRequestError(error) ? error.message : '更新场馆状态失败，请稍后重试');
    } finally {
      statusUpdating.value = false;
    }
  }

  return {
    merchantStore,
    isMerchantDisabled,
    loadingVenues,
    venuesError,
    allVenues,
    totalVenuesCount,
    openVenuesCount,
    pendingReviewVenuesCount,
    forcedOfflineVenuesCount,
    quickFilter,
    filteredVenues,
    pagedVenues,
    page,
    pageSize,
    totalPages,
    loadingOrders,
    ordersError,
    recentOrders,
    totalOrdersCount,
    todayOrdersCount,
    orderDrawerOpen,
    orderDetailLoading,
    orderDetailError,
    activeOrderDetail,
    statusConfirmOpen,
    statusTargetVenue,
    statusNextValue,
    statusUpdating,
    setQuickFilter,
    hasPendingAppeal,
    canQuickSwitchStatus,
    fetchVenuesAndAppeals,
    fetchOrdersOverview,
    refreshAll,
    openOrderDetail,
    retryOrderDetail,
    requestVenueStatusSwitch,
    confirmVenueStatusSwitch,
  };
}

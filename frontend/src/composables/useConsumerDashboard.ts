import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { bookingApi } from '@/api/booking';
import { merchantApi } from '@/api/merchant';
import { venueApi } from '@/api/venue';
import { useAppToast } from '@/domain/portalTheme';
import { useAuthStore } from '@/stores/auth';
import { useMerchantStore } from '@/stores/merchant';
import { isApiRequestError } from '@/types/api';
import type { BookingStatus, BookingSummary } from '@/types/booking';
import type { MerchantApplication } from '@/types/merchant';
import type { SportType, VenueSummary } from '@/types/venue';

const ACTIVE_BOOKING_STATUSES: ReadonlySet<BookingStatus> = new Set([
  'CREATING',
  'ORDER_PENDING',
  'PENDING_PAYMENT',
  'CONFIRMING',
  'CONFIRMED',
  'CANCEL_PENDING',
]);

export function useConsumerDashboard() {
  const router = useRouter();
  const authStore = useAuthStore();
  const merchantStore = useMerchantStore();
  const toast = useAppToast();

  const searchKeyword = ref('');
  const loadingVenues = ref(false);
  const venuesError = ref('');
  const featuredVenues = ref<VenueSummary[]>([]);
  const upcomingBookings = ref<BookingSummary[]>([]);

  const merchantDrawerOpen = ref(false);
  const myMerchantApplication = ref<MerchantApplication | null>(null);

  const nowMs = ref(Date.now());
  let tickTimer: ReturnType<typeof setInterval> | null = null;

  const isMerchant = computed(() => authStore.hasRole(['MERCHANT']));
  const isAdmin = computed(() => authStore.hasRole(['PLATFORM_ADMIN']));
  const canShowMerchantEntry = computed(
    () => Boolean(authStore.user) && !isMerchant.value && !isAdmin.value,
  );

  const activeBookings = computed(() =>
    upcomingBookings.value
      .filter((item) => ACTIVE_BOOKING_STATUSES.has(item.bookingStatus))
      .slice(0, 2),
  );

  const hasPendingCountdown = computed(() =>
    activeBookings.value.some((item) => item.bookingStatus === 'PENDING_PAYMENT' && item.holdExpiresAt),
  );

  function getRemainingMs(holdExpiresAt?: string | null): number {
    if (!holdExpiresAt) return 0;
    const deadline = new Date(holdExpiresAt).getTime();
    if (Number.isNaN(deadline)) return 0;
    return Math.max(0, deadline - nowMs.value);
  }

  function goSearchVenues(sportType?: SportType): void {
    const query: Record<string, string> = {};
    const keyword = searchKeyword.value.trim();
    if (keyword) query.keyword = keyword;
    if (sportType) query.sportType = sportType;
    void router.push({ name: 'venues', query });
  }

  function goToBookingAction(booking: BookingSummary): void {
    if (booking.bookingStatus === 'PENDING_PAYMENT' && booking.orderId) {
      void router.push({ name: 'order-detail', params: { orderId: booking.orderId } });
      return;
    }
    void router.push({ name: 'bookings' });
  }

  async function loadHomeData(): Promise<void> {
    loadingVenues.value = true;
    venuesError.value = '';
    try {
      const [venueRes, bookingRes] = await Promise.allSettled([
        venueApi.listPublicVenues({ page: 1, pageSize: 6 }),
        bookingApi.listMyBookings({ page: 1, pageSize: 6 }),
      ]);

      if (venueRes.status === 'fulfilled') {
        featuredVenues.value = venueRes.value.items;
      } else {
        venuesError.value = isApiRequestError(venueRes.reason)
          ? venueRes.reason.message
          : '加载精选场馆失败，请重试';
      }

      if (bookingRes.status === 'fulfilled') {
        upcomingBookings.value = bookingRes.value.items;
      }
    } finally {
      loadingVenues.value = false;
    }
  }

  async function loadMyMerchantApplication(): Promise<void> {
    if (isMerchant.value) {
      await merchantStore.fetchMyMerchant();
      return;
    }
    if (!canShowMerchantEntry.value) return;

    try {
      myMerchantApplication.value = await merchantApi.getMyApplication();
    } catch (error) {
      if (isApiRequestError(error) && error.status === 404) {
        myMerchantApplication.value = null;
      }
    }
  }

  function handleMerchantApplicationSuccess(application: MerchantApplication): void {
    myMerchantApplication.value = application;
    toast.success('商家入驻申请已提交，请等待平台审核');
  }

  onMounted(() => {
    void loadHomeData();
    void loadMyMerchantApplication();
    tickTimer = setInterval(() => {
      if (hasPendingCountdown.value) {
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
    searchKeyword,
    loadingVenues,
    venuesError,
    featuredVenues,
    activeBookings,
    merchantDrawerOpen,
    myMerchantApplication,
    merchantStore,
    isMerchant,
    isAdmin,
    canShowMerchantEntry,
    getRemainingMs,
    goSearchVenues,
    goToBookingAction,
    loadHomeData,
    handleMerchantApplicationSuccess,
  };
}

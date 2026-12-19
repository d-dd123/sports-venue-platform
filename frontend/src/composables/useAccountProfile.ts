import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { bookingApi } from '@/api/booking';
import { merchantApi } from '@/api/merchant';
import { orderApi } from '@/api/order';
import { useAppToast } from '@/domain/portalTheme';
import { useAuthStore } from '@/stores/auth';
import { useMerchantStore } from '@/stores/merchant';
import { isApiRequestError } from '@/types/api';
import type { UserProfile } from '@/types/auth';
import type { MerchantApplication } from '@/types/merchant';

export function useAccountProfile() {
  const router = useRouter();
  const authStore = useAuthStore();
  const merchantStore = useMerchantStore();
  const toast = useAppToast();

  const reloading = ref(false);
  const bookingCount = ref<number | null>(null);
  const orderCount = ref<number | null>(null);

  const nicknameModalOpen = ref(false);
  const phoneModalOpen = ref(false);
  const passwordModalOpen = ref(false);
  const merchantDrawerOpen = ref(false);
  const logoutConfirmOpen = ref(false);
  const myMerchantApplication = ref<MerchantApplication | null>(null);

  const isMerchant = computed(() => authStore.hasRole(['MERCHANT']));
  const isAdmin = computed(() => authStore.hasRole(['PLATFORM_ADMIN']));
  const canShowMerchantEntry = computed(
    () => Boolean(authStore.user) && !isMerchant.value && !isAdmin.value,
  );
  const avatarInitial = computed(() => {
    const nickname = authStore.user?.nickname?.trim();
    return nickname ? Array.from(nickname)[0]!.toUpperCase() : '星';
  });

  async function loadOverviewCounts(): Promise<void> {
    const [bookingRes, orderRes] = await Promise.allSettled([
      bookingApi.listMyBookings({ page: 1, pageSize: 1 }),
      orderApi.listMyOrders({ page: 1, pageSize: 1 }),
    ]);
    if (bookingRes.status === 'fulfilled') {
      bookingCount.value = bookingRes.value.total;
    }
    if (orderRes.status === 'fulfilled') {
      orderCount.value = orderRes.value.total;
    }
  }

  async function loadMyMerchantApplication(): Promise<void> {
    if (isMerchant.value) {
      myMerchantApplication.value = null;
      await merchantStore.fetchMyMerchant();
      return;
    }
    if (!canShowMerchantEntry.value) {
      myMerchantApplication.value = null;
      return;
    }
    try {
      myMerchantApplication.value = await merchantApi.getMyApplication();
    } catch (error) {
      if (isApiRequestError(error) && error.status === 404) {
        myMerchantApplication.value = null;
      }
    }
  }

  async function handleReloadUser(): Promise<void> {
    if (reloading.value) return;
    reloading.value = true;
    try {
      await authStore.fetchCurrentUser();
      await Promise.all([loadMyMerchantApplication(), loadOverviewCounts()]);
      toast.success('个人资料已同步');
    } catch (error) {
      toast.error(isApiRequestError(error) ? error.message : '同步个人资料失败');
    } finally {
      reloading.value = false;
    }
  }

  function handleMerchantApplicationSuccess(application: MerchantApplication): void {
    myMerchantApplication.value = application;
    toast.success('商家入驻申请已提交，请等待平台审核');
  }

  function handleNicknameUpdated(): void {
    toast.success('用户昵称已更新');
  }

  async function handlePhoneChanged(result: {
    profile: UserProfile;
    phoneChanged: boolean;
    reloggedIn: boolean;
  }): Promise<void> {
    if (result.phoneChanged && result.reloggedIn) {
      toast.success(`登录手机号已更换为 ${result.profile.phone}`);
      return;
    }
    if (result.phoneChanged) {
      toast.warning(`手机号已更换为 ${result.profile.phone}，请使用新手机号重新登录`);
      merchantStore.reset();
      await router.replace({ name: 'login' });
      return;
    }
    toast.info('当前已绑定该手机号，无需重复更换');
  }

  async function handlePasswordChanged(): Promise<void> {
    merchantStore.reset();
    toast.success('登录密码已更新，请使用新密码重新登录');
    await router.replace({ name: 'login' });
  }

  async function executeLogout(): Promise<void> {
    try {
      await authStore.logout();
      // 修复 D-05：退出登录同步重置 merchantStore，防止切换账号残留旧商家状态
      merchantStore.reset();
      logoutConfirmOpen.value = false;
      toast.success('已安全退出登录');
      await router.replace({ name: 'login' });
    } catch (error) {
      toast.error(isApiRequestError(error) ? error.message : '退出登录失败，请稍后重试');
    }
  }

  onMounted(() => {
    void loadMyMerchantApplication();
    void loadOverviewCounts();
  });

  return {
    authStore,
    merchantStore,
    reloading,
    bookingCount,
    orderCount,
    nicknameModalOpen,
    phoneModalOpen,
    passwordModalOpen,
    merchantDrawerOpen,
    logoutConfirmOpen,
    myMerchantApplication,
    isMerchant,
    isAdmin,
    canShowMerchantEntry,
    avatarInitial,
    handleReloadUser,
    handleMerchantApplicationSuccess,
    handleNicknameUpdated,
    handlePhoneChanged,
    handlePasswordChanged,
    executeLogout,
  };
}

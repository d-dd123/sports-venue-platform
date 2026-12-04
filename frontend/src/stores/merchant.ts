import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import { appealApi } from '@/api/appeal';
import { merchantApi } from '@/api/merchant';
import { isApiRequestError } from '@/types/api';
import type { GovernanceAppealSummary } from '@/types/appeal';
import type { MerchantApplication } from '@/types/merchant';

/**
 * 商家主体状态与全局停用申诉摘要缓存。
 */
export const useMerchantStore = defineStore('merchant', () => {
  const profile = ref<MerchantApplication | null>(null);
  const pendingMerchantAppeal = ref<GovernanceAppealSummary | null>(null);
  const loaded = ref(false);
  const loading = ref(false);
  let inflight: Promise<MerchantApplication | null> | null = null;

  const isDisabled = computed(() => profile.value?.merchantStatus === 'DISABLED');
  const isActive = computed(() => profile.value?.merchantStatus === 'ACTIVE');
  const disableReason = computed(() => profile.value?.reviewReason?.trim() || '');

  async function refreshPendingMerchantAppeal(): Promise<void> {
    if (!isDisabled.value) {
      pendingMerchantAppeal.value = null;
      return;
    }
    try {
      const page = await appealApi.listMyAppeals({
        targetType: 'MERCHANT',
        status: 'PENDING',
        page: 1,
        pageSize: 1,
      });
      pendingMerchantAppeal.value = page.items[0] ?? null;
    } catch {
      pendingMerchantAppeal.value = null;
    }
  }

  async function fetchMyMerchant(force = false): Promise<MerchantApplication | null> {
    if (loaded.value && !force) {
      return profile.value;
    }
    if (inflight && !force) {
      return inflight;
    }

    loading.value = true;
    inflight = (async () => {
      try {
        const result = await merchantApi.getMyApplication();
        profile.value = result;
        loaded.value = true;
        if (result.merchantStatus === 'DISABLED') {
          await refreshPendingMerchantAppeal();
        } else {
          pendingMerchantAppeal.value = null;
        }
        return result;
      } catch (error) {
        if (isApiRequestError(error) && (error.status === 404 || error.status === 403)) {
          profile.value = null;
          pendingMerchantAppeal.value = null;
          loaded.value = true;
          return null;
        }
        return profile.value;
      } finally {
        loading.value = false;
        inflight = null;
      }
    })();

    return inflight;
  }

  function reset(): void {
    profile.value = null;
    pendingMerchantAppeal.value = null;
    loaded.value = false;
    loading.value = false;
    inflight = null;
  }

  return {
    profile,
    pendingMerchantAppeal,
    loaded,
    loading,
    isDisabled,
    isActive,
    disableReason,
    fetchMyMerchant,
    refreshPendingMerchantAppeal,
    reset,
  };
});

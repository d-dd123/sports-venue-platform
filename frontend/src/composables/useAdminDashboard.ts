import { computed, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { appealApi } from '@/api/appeal';
import { merchantApi } from '@/api/merchant';
import { orderApi } from '@/api/order';
import { venueApi } from '@/api/venue';
import { useAppToast } from '@/domain/portalTheme';
import { isApiRequestError } from '@/types/api';
import type { MerchantApplication, MerchantStatus } from '@/types/merchant';
import type { VenueSummary } from '@/types/venue';

export type AdminHomeTab = 'pending-merchants' | 'pending-venues' | 'merchants';

export type AdminGovernanceAction =
  | { kind: 'APPROVE_MERCHANT'; target: MerchantApplication }
  | { kind: 'REJECT_MERCHANT'; target: MerchantApplication }
  | { kind: 'DISABLE_MERCHANT'; target: MerchantApplication }
  | { kind: 'ENABLE_MERCHANT'; target: MerchantApplication }
  | { kind: 'APPROVE_VENUE'; target: VenueSummary }
  | { kind: 'REJECT_VENUE'; target: VenueSummary };

export function useAdminDashboard() {
  const route = useRoute();
  const router = useRouter();
  const toast = useAppToast();

  // Top Metric Strip (100% real totals from backend APIs)
  const loadingMetrics = ref(false);
  const pendingMerchantCount = ref(0);
  const pendingVenueCount = ref(0);
  const pendingAppealCount = ref(0);
  const platformOrderCount = ref(0);

  // Active task tab synced with ?tab=
  const activeTab = ref<AdminHomeTab>('pending-merchants');

  // Pending Merchants tab state
  const pendingMerchantsLoading = ref(false);
  const pendingMerchantsError = ref('');
  const pendingMerchants = ref<MerchantApplication[]>([]);
  const pendingMerchantsPage = ref(1);
  const pendingMerchantsTotal = ref(0);

  // Pending Venues tab state (global queue across all merchants)
  const pendingVenuesLoading = ref(false);
  const pendingVenuesError = ref('');
  const pendingVenues = ref<VenueSummary[]>([]);
  const pendingVenuesPage = ref(1);
  const pendingVenuesTotal = ref(0);

  // All Merchants Directory tab state
  const merchantsLoading = ref(false);
  const merchantsError = ref('');
  const merchants = ref<MerchantApplication[]>([]);
  const merchantsPage = ref(1);
  const merchantsTotal = ref(0);
  const merchantStatusFilter = ref<MerchantStatus | ''>('');
  const pendingVenueByMerchant = ref<Record<string, number>>({});

  const pageSize = 10;

  // Right-side Merchant Dossier Drawer
  const dossierOpen = ref(false);
  const dossierMerchant = ref<MerchantApplication | null>(null);
  const dossierVenuesLoading = ref(false);
  const dossierVenuesError = ref('');
  const dossierVenues = ref<VenueSummary[]>([]);

  // Governance Action Confirmation Modal
  const actionModalOpen = ref(false);
  const currentAction = ref<AdminGovernanceAction | null>(null);
  const actionReason = ref('');
  const actionReasonError = ref('');
  const actionSubmitError = ref('');
  const actionSubmitting = ref(false);

  const actionMeta = computed(() => {
    const act = currentAction.value;
    if (!act) {
      return {
        title: '',
        subtitle: '',
        warningTone: 'info' as 'info' | 'warning' | 'danger',
        impactWarning: '',
        confirmText: '确认执行',
        confirmVariant: 'primary' as 'primary' | 'danger',
      };
    }
    switch (act.kind) {
      case 'APPROVE_MERCHANT':
        return {
          title: '通过商家入驻申请',
          subtitle: `${act.target.businessName}（联系人：${act.target.contactName}）`,
          warningTone: 'info' as const,
          impactWarning:
            '通过后将自动激活申请人的商家成员授权并授予 MERCHANT 角色，该账号旧登录会话将刷新生效。',
          confirmText: '确认通过入驻',
          confirmVariant: 'primary' as const,
        };
      case 'REJECT_MERCHANT':
        return {
          title: '驳回商家入驻申请',
          subtitle: `${act.target.businessName}（联系人：${act.target.contactName}）`,
          warningTone: 'warning' as const,
          impactWarning: '驳回后原因将直接展示给申请人，申请人可在原记录上修改资料后重新提交审核。',
          confirmText: '确认驳回申请',
          confirmVariant: 'danger' as const,
        };
      case 'DISABLE_MERCHANT':
        return {
          title: '停用商家主体',
          subtitle: `${act.target.businessName}（ID: ${act.target.merchantId}）`,
          warningTone: 'danger' as const,
          impactWarning:
            '高危治理操作：停用后该商家旗下全部场馆将立即从消费端下线不可预约，商家工作台进入全局只读保护（仅允许查看历史订单与提交恢复申诉）。',
          confirmText: '确认停用商家',
          confirmVariant: 'danger' as const,
        };
      case 'ENABLE_MERCHANT':
        return {
          title: '恢复启用商家主体',
          subtitle: `${act.target.businessName}（ID: ${act.target.merchantId}）`,
          warningTone: 'info' as const,
          impactWarning:
            '恢复后商家将恢复完整经营权限，且该商家名下待审核的主体恢复申诉将由系统自动关闭（CLOSED）。',
          confirmText: '确认恢复启用',
          confirmVariant: 'primary' as const,
        };
      case 'APPROVE_VENUE':
        return {
          title: '通过场馆资料审核',
          subtitle: `${act.target.venueName}（ID: ${act.target.venueId}）`,
          warningTone: 'info' as const,
          impactWarning:
            '审核通过后，商家可在配置好场地、营业排期与价格规则后自行开启营业。',
          confirmText: '确认审核通过',
          confirmVariant: 'primary' as const,
        };
      case 'REJECT_VENUE':
        return {
          title: '驳回场馆资料审核',
          subtitle: `${act.target.venueName}（ID: ${act.target.venueId}）`,
          warningTone: 'warning' as const,
          impactWarning: '驳回原因将反馈至商家端场馆详情页，商家需修改资料重新提审。',
          confirmText: '确认驳回审核',
          confirmVariant: 'danger' as const,
        };
    }
  });

  async function fetchMetrics(): Promise<void> {
    loadingMetrics.value = true;
    try {
      const [mRes, vRes, aRes, oRes] = await Promise.allSettled([
        merchantApi.listApplications({ status: 'PENDING', page: 1, pageSize: 1 }),
        venueApi.listAdminVenues({ reviewStatus: 'PENDING', page: 1, pageSize: 100 }),
        appealApi.listAdminAppeals({ status: 'PENDING', page: 1, pageSize: 1 }),
        orderApi.listAdminOrders({ page: 1, pageSize: 1 }),
      ]);
      if (mRes.status === 'fulfilled') pendingMerchantCount.value = mRes.value.total;
      if (vRes.status === 'fulfilled') {
        pendingVenueCount.value = vRes.value.total;
        const map: Record<string, number> = {};
        for (const v of vRes.value.items) {
          map[v.merchantId] = (map[v.merchantId] ?? 0) + 1;
        }
        pendingVenueByMerchant.value = map;
      }
      if (aRes.status === 'fulfilled') pendingAppealCount.value = aRes.value.total;
      if (oRes.status === 'fulfilled') platformOrderCount.value = oRes.value.total;
    } finally {
      loadingMetrics.value = false;
    }
  }

  async function fetchPendingMerchants(): Promise<void> {
    pendingMerchantsLoading.value = true;
    pendingMerchantsError.value = '';
    try {
      const res = await merchantApi.listApplications({
        status: 'PENDING',
        page: pendingMerchantsPage.value,
        pageSize,
      });
      pendingMerchants.value = res.items;
      pendingMerchantsTotal.value = res.total;
      pendingMerchantCount.value = res.total;
    } catch (error) {
      pendingMerchantsError.value = isApiRequestError(error)
        ? error.message
        : '加载待审商家入驻队列失败';
    } finally {
      pendingMerchantsLoading.value = false;
    }
  }

  async function fetchPendingVenues(): Promise<void> {
    pendingVenuesLoading.value = true;
    pendingVenuesError.value = '';
    try {
      const res = await venueApi.listAdminVenues({
        reviewStatus: 'PENDING',
        page: pendingVenuesPage.value,
        pageSize,
      });
      pendingVenues.value = res.items;
      pendingVenuesTotal.value = res.total;
      pendingVenueCount.value = res.total;
    } catch (error) {
      pendingVenuesError.value = isApiRequestError(error)
        ? error.message
        : '加载待审场馆队列失败';
    } finally {
      pendingVenuesLoading.value = false;
    }
  }

  async function fetchMerchants(): Promise<void> {
    merchantsLoading.value = true;
    merchantsError.value = '';
    try {
      const res = await merchantApi.listApplications({
        status: merchantStatusFilter.value,
        page: merchantsPage.value,
        pageSize,
      });
      merchants.value = res.items;
      merchantsTotal.value = res.total;
    } catch (error) {
      merchantsError.value = isApiRequestError(error)
        ? error.message
        : '加载全部商家名录失败';
    } finally {
      merchantsLoading.value = false;
    }
  }

  async function loadActiveTab(): Promise<void> {
    if (activeTab.value === 'pending-merchants') {
      await fetchPendingMerchants();
    } else if (activeTab.value === 'pending-venues') {
      await fetchPendingVenues();
    } else {
      await fetchMerchants();
    }
  }

  async function switchTab(tab: AdminHomeTab): Promise<void> {
    activeTab.value = tab;
    const nextQuery: Record<string, string | null | (string | null)[] | undefined> = {
      ...route.query,
      tab,
    };
    if (tab !== 'merchants') {
      delete nextQuery.merchantId;
    }
    void router.replace({ query: nextQuery });
    await loadActiveTab();
  }

  async function fetchDossierVenues(merchantId: string): Promise<void> {
    dossierVenuesLoading.value = true;
    dossierVenuesError.value = '';
    try {
      const res = await venueApi.listAdminVenues({
        merchantId,
        page: 1,
        pageSize: 100,
      });
      dossierVenues.value = res.items;
    } catch (error) {
      dossierVenuesError.value = isApiRequestError(error)
        ? error.message
        : '加载该商家旗下场馆失败';
    } finally {
      dossierVenuesLoading.value = false;
    }
  }

  function openMerchantDossier(merchant: MerchantApplication): void {
    dossierMerchant.value = merchant;
    dossierVenues.value = [];
    dossierVenuesError.value = '';
    dossierOpen.value = true;
    if (merchant.merchantStatus === 'ACTIVE' || merchant.merchantStatus === 'DISABLED') {
      void fetchDossierVenues(merchant.merchantId);
    }
  }

  function openGovernanceAction(action: AdminGovernanceAction): void {
    currentAction.value = action;
    actionReasonError.value = '';
    actionSubmitError.value = '';
    if (action.kind === 'APPROVE_MERCHANT') {
      actionReason.value = '资料核验通过，开通商家运营权限';
    } else if (action.kind === 'ENABLE_MERCHANT') {
      actionReason.value = '核查通过，恢复商家主体正常合作状态';
    } else if (action.kind === 'APPROVE_VENUE') {
      actionReason.value = '场馆基础资料与经营信息核验通过';
    } else {
      actionReason.value = '';
    }
    actionModalOpen.value = true;
  }

  async function submitGovernanceAction(): Promise<void> {
    if (actionSubmitting.value || !currentAction.value) return;
    actionSubmitting.value = true;
    actionReasonError.value = '';
    actionSubmitError.value = '';

    const reason = actionReason.value.trim();
    if (!reason) {
      actionReasonError.value = '请填写具体的审核或治理原因（不可仅输入空格）';
      actionSubmitting.value = false;
      return;
    }
    if (reason.length > 512) {
      actionReasonError.value = '说明长度不能超过 512 个字符';
      actionSubmitting.value = false;
      return;
    }

    const act = currentAction.value;
    try {
      if (act.kind === 'APPROVE_MERCHANT' || act.kind === 'REJECT_MERCHANT') {
        const updated = await merchantApi.reviewApplication(act.target.merchantId, {
          decision: act.kind === 'APPROVE_MERCHANT' ? 'APPROVE' : 'REJECT',
          reason,
        });
        if (dossierMerchant.value?.merchantId === updated.merchantId) {
          dossierMerchant.value = updated;
        }
        toast.success(act.kind === 'APPROVE_MERCHANT' ? '已通过商家入驻申请' : '已驳回商家入驻申请');
      } else if (act.kind === 'DISABLE_MERCHANT' || act.kind === 'ENABLE_MERCHANT') {
        const updated = await merchantApi.updateMerchantStatus(act.target.merchantId, {
          merchantStatus: act.kind === 'DISABLE_MERCHANT' ? 'DISABLED' : 'ACTIVE',
          reason,
        });
        if (dossierMerchant.value?.merchantId === updated.merchantId) {
          dossierMerchant.value = updated;
        }
        toast.success(act.kind === 'DISABLE_MERCHANT' ? '已停用该商家主体' : '已恢复启用该商家主体');
      } else if (act.kind === 'APPROVE_VENUE' || act.kind === 'REJECT_VENUE') {
        await venueApi.reviewVenue(act.target.venueId, {
          decision: act.kind === 'APPROVE_VENUE' ? 'APPROVE' : 'REJECT',
          reason,
        });
        toast.success(act.kind === 'APPROVE_VENUE' ? '已通过场馆审核' : '已驳回场馆审核');
      }

      actionModalOpen.value = false;
      await Promise.all([fetchMetrics(), loadActiveTab()]);
      if (dossierOpen.value && dossierMerchant.value) {
        if (
          dossierMerchant.value.merchantStatus === 'ACTIVE' ||
          dossierMerchant.value.merchantStatus === 'DISABLED'
        ) {
          void fetchDossierVenues(dossierMerchant.value.merchantId);
        }
      }
    } catch (error) {
      actionSubmitError.value = isApiRequestError(error)
        ? error.message
        : '操作执行失败，请稍后重试';
    } finally {
      actionSubmitting.value = false;
    }
  }

  async function refreshAll(): Promise<void> {
    await Promise.all([fetchMetrics(), loadActiveTab()]);
  }

  async function initFromRoute(): Promise<void> {
    const rawTab = typeof route.query.tab === 'string' ? route.query.tab : '';
    const focusMerchantId =
      typeof route.query.merchantId === 'string' ? route.query.merchantId.trim() : '';

    if (focusMerchantId) {
      activeTab.value = 'merchants';
    } else if (
      rawTab === 'pending-merchants' ||
      rawTab === 'pending-venues' ||
      rawTab === 'merchants'
    ) {
      activeTab.value = rawTab;
    } else {
      activeTab.value = 'pending-merchants';
    }

    await fetchMetrics();

    // Auto-fallback to merchants directory if default tab has 0 pending items and user did not pin ?tab=
    if (
      !rawTab &&
      !focusMerchantId &&
      pendingMerchantCount.value === 0 &&
      pendingVenueCount.value > 0
    ) {
      activeTab.value = 'pending-venues';
    } else if (
      !rawTab &&
      !focusMerchantId &&
      pendingMerchantCount.value === 0 &&
      pendingVenueCount.value === 0
    ) {
      activeTab.value = 'merchants';
    }

    await loadActiveTab();

    if (focusMerchantId) {
      const found = merchants.value.find((m) => m.merchantId === focusMerchantId);
      if (found) {
        openMerchantDossier(found);
      }
    }
  }

  return {
    loadingMetrics,
    pendingMerchantCount,
    pendingVenueCount,
    pendingAppealCount,
    platformOrderCount,
    activeTab,
    pageSize,
    pendingMerchantsLoading,
    pendingMerchantsError,
    pendingMerchants,
    pendingMerchantsPage,
    pendingMerchantsTotal,
    pendingVenuesLoading,
    pendingVenuesError,
    pendingVenues,
    pendingVenuesPage,
    pendingVenuesTotal,
    merchantsLoading,
    merchantsError,
    merchants,
    merchantsPage,
    merchantsTotal,
    merchantStatusFilter,
    pendingVenueByMerchant,
    dossierOpen,
    dossierMerchant,
    dossierVenuesLoading,
    dossierVenuesError,
    dossierVenues,
    actionModalOpen,
    currentAction,
    actionMeta,
    actionReason,
    actionReasonError,
    actionSubmitError,
    actionSubmitting,
    switchTab,
    fetchPendingMerchants,
    fetchPendingVenues,
    fetchMerchants,
    fetchDossierVenues,
    openMerchantDossier,
    openGovernanceAction,
    submitGovernanceAction,
    refreshAll,
    initFromRoute,
  };
}

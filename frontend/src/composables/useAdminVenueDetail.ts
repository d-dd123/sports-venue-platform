import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { courtApi } from '@/api/court';
import { venueApi } from '@/api/venue';
import { useAppToast } from '@/domain/portalTheme';
import { isApiRequestError } from '@/types/api';
import type { CourtStatus, CourtSummary } from '@/types/court';
import { SPORT_TYPE_LABEL_MAP, type SportType, type VenueSummary } from '@/types/venue';

export type AdminVenueActionMode = 'APPROVE' | 'REJECT' | 'FORCE_OFFLINE' | 'RESTORE';
export type AdminVenueWorkspaceTab = 'courts' | 'schedules' | 'pricing';

const VALID_TABS: AdminVenueWorkspaceTab[] = ['courts', 'schedules', 'pricing'];

export const ADMIN_VENUE_ACTION_META: Record<
  AdminVenueActionMode,
  {
    title: string;
    confirmText: string;
    tone: 'primary' | 'warning' | 'danger';
    impact: string;
    defaultReason: string;
    placeholder: string;
  }
> = {
  APPROVE: {
    title: '通过场馆审核',
    confirmText: '确认通过审核',
    tone: 'primary',
    impact: '审核通过后，该场馆将具备自主切换营业状态的权限（默认维持未上架，由商家确认排期与定价后开启营业）。',
    defaultReason: '场馆信息核验通过，允许商家配置营业状态',
    placeholder: '请输入审核通过说明（写入平台审计记录）',
  },
  REJECT: {
    title: '驳回场馆审核',
    confirmText: '确认驳回',
    tone: 'danger',
    impact: '驳回后场馆审核状态置为「已驳回」，驳回原因将展示给商家；商家修改资料保存后可重新提交审核。',
    defaultReason: '',
    placeholder: '请明确说明资料缺失或不符合规范之处，便于商家整改重提',
  },
  FORCE_OFFLINE: {
    title: '平台强制下架场馆',
    confirmText: '确认强制下架',
    tone: 'danger',
    impact: '强制下架后场馆立即从消费端隐藏，其场地、排期与价格配置将锁定为只读；已确认的历史订单不受影响。商家整改后可发起申诉。',
    defaultReason: '',
    placeholder: '请输入平台强制下架的违规事实或风控依据（必填）',
  },
  RESTORE: {
    title: '解除强制下架并恢复场馆',
    confirmText: '确认恢复场馆',
    tone: 'primary',
    impact: '恢复后将解除平台强制下架并将场馆置为「未上架」，同时自动关闭该场馆名下所有待审核的整改申诉。',
    defaultReason: '整改核验通过，解除平台强制下架并恢复为未上架状态',
    placeholder: '请输入核验恢复依据说明',
  },
};

function normalizeTab(raw: unknown): AdminVenueWorkspaceTab {
  if (typeof raw === 'string' && VALID_TABS.includes(raw as AdminVenueWorkspaceTab)) {
    return raw as AdminVenueWorkspaceTab;
  }
  return 'courts';
}

export function useAdminVenueDetail() {
  const route = useRoute();
  const router = useRouter();
  const toast = useAppToast();

  const venueId = computed(() => String(route.params.venueId || ''));
  const backMerchantId = computed(() => {
    const raw = route.query.merchantId;
    return typeof raw === 'string' && raw.trim() ? raw.trim() : '';
  });

  const loadingVenue = ref(false);
  const venueError = ref('');
  const venue = ref<VenueSummary | null>(null);

  const loadingCourts = ref(false);
  const courtsError = ref('');
  const courts = ref<CourtSummary[]>([]);

  const activeTab = ref<AdminVenueWorkspaceTab>(normalizeTab(route.query.tab));
  const activeSportTab = ref<string>('ALL');
  const statusFilter = ref<CourtStatus | 'ALL'>('ALL');

  // Governance action modal state
  const actionModalOpen = ref(false);
  const actionSubmitting = ref(false);
  const actionMode = ref<AdminVenueActionMode>('APPROVE');
  const actionReason = ref('');
  const actionReasonError = ref('');
  const actionSubmitError = ref('');

  const activeCourtCount = computed(
    () => courts.value.filter((item) => item.courtStatus === 'ACTIVE').length,
  );
  const disabledCourtCount = computed(
    () => courts.value.filter((item) => item.courtStatus === 'DISABLED').length,
  );

  const sportTabItems = computed(() =>
    (venue.value?.sportTypes ?? []).map((sport) => ({
      value: sport,
      label: SPORT_TYPE_LABEL_MAP[sport] ?? sport,
      count: courts.value.filter((c) => c.sportType === sport).length,
    })),
  );

  const filteredCourts = computed(() =>
    courts.value.filter((item) => {
      if (activeSportTab.value !== 'ALL' && item.sportType !== activeSportTab.value) {
        return false;
      }
      if (statusFilter.value !== 'ALL' && item.courtStatus !== statusFilter.value) {
        return false;
      }
      return true;
    }),
  );

  function setTab(nextTab: AdminVenueWorkspaceTab): void {
    activeTab.value = nextTab;
    const currentQueryTab = typeof route.query.tab === 'string' ? route.query.tab : undefined;
    if (currentQueryTab !== nextTab) {
      void router.replace({
        query: { ...route.query, tab: nextTab },
      });
    }
  }

  watch(
    () => route.query.tab,
    (rawTab) => {
      const normalized = normalizeTab(rawTab);
      if (normalized !== activeTab.value) {
        activeTab.value = normalized;
      }
    },
  );

  function goBack(): void {
    const targetMerchantId = backMerchantId.value || venue.value?.merchantId;
    void router.push({
      name: 'admin',
      query: targetMerchantId ? { merchantId: targetMerchantId } : {},
    });
  }

  async function fetchVenue(): Promise<void> {
    if (!venueId.value) return;
    loadingVenue.value = true;
    venueError.value = '';
    try {
      let currentPage = 1;
      let found: VenueSummary | null = null;
      while (!found) {
        const result = await venueApi.listAdminVenues({ page: currentPage, pageSize: 100 });
        found = result.items.find((item) => item.venueId === venueId.value) ?? null;
        if (found || currentPage * result.pageSize >= result.total || result.items.length === 0) {
          break;
        }
        currentPage += 1;
      }
      if (!found) {
        toast.error('未找到该场馆记录');
        goBack();
        return;
      }
      venue.value = found;
      if (
        activeSportTab.value !== 'ALL' &&
        !found.sportTypes.includes(activeSportTab.value as SportType)
      ) {
        activeSportTab.value = 'ALL';
      }
    } catch (error) {
      venueError.value = isApiRequestError(error) ? error.message : '加载场馆监管信息失败，请重试';
    } finally {
      loadingVenue.value = false;
    }
  }

  async function fetchCourts(): Promise<void> {
    if (!venueId.value) return;
    loadingCourts.value = true;
    courtsError.value = '';
    try {
      courts.value = await courtApi.listVenueCourts(venueId.value);
    } catch (error) {
      courtsError.value = isApiRequestError(error) ? error.message : '加载场地列表失败，请重试';
    } finally {
      loadingCourts.value = false;
    }
  }

  async function refreshAll(): Promise<void> {
    await Promise.all([fetchVenue(), fetchCourts()]);
  }

  function openActionModal(mode: AdminVenueActionMode): void {
    actionMode.value = mode;
    actionReason.value = ADMIN_VENUE_ACTION_META[mode].defaultReason;
    actionReasonError.value = '';
    actionSubmitError.value = '';
    actionModalOpen.value = true;
  }

  async function submitAction(): Promise<void> {
    if (actionSubmitting.value || !venue.value) return;
    actionReasonError.value = '';
    actionSubmitError.value = '';

    const trimmed = actionReason.value.trim();
    if (!trimmed) {
      actionReasonError.value = '请填写审核或监管说明（不可为空白字符）';
      return;
    }
    if (trimmed.length > 512) {
      actionReasonError.value = '说明长度不能超过 512 个字符';
      return;
    }

    actionSubmitting.value = true;
    try {
      if (actionMode.value === 'APPROVE' || actionMode.value === 'REJECT') {
        venue.value = await venueApi.reviewVenue(venue.value.venueId, {
          decision: actionMode.value,
          reason: trimmed,
        });
      } else if (actionMode.value === 'FORCE_OFFLINE') {
        venue.value = await venueApi.forceOfflineVenue(venue.value.venueId, { reason: trimmed });
      } else {
        venue.value = await venueApi.restoreVenue(venue.value.venueId, { reason: trimmed });
      }

      toast.success(`${ADMIN_VENUE_ACTION_META[actionMode.value].title}已生效`);
      actionModalOpen.value = false;
    } catch (error) {
      actionSubmitError.value = isApiRequestError(error)
        ? error.message
        : '提交监管操作失败，请稍后重试';
    } finally {
      actionSubmitting.value = false;
    }
  }

  watch(
    () => venueId.value,
    () => {
      void refreshAll();
    },
  );

  onMounted(() => {
    void refreshAll();
  });

  return {
    venueId,
    loadingVenue,
    venueError,
    venue,
    loadingCourts,
    courtsError,
    courts,
    activeTab,
    setTab,
    activeSportTab,
    statusFilter,
    activeCourtCount,
    disabledCourtCount,
    sportTabItems,
    filteredCourts,
    actionModalOpen,
    actionSubmitting,
    actionMode,
    actionReason,
    actionReasonError,
    actionSubmitError,
    goBack,
    fetchVenue,
    fetchCourts,
    refreshAll,
    openActionModal,
    submitAction,
  };
}

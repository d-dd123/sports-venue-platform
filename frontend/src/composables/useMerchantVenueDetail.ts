import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { appealApi } from '@/api/appeal';
import { courtApi } from '@/api/court';
import { pricingApi } from '@/api/pricing';
import { scheduleApi } from '@/api/schedule';
import { venueApi } from '@/api/venue';
import { useAppToast } from '@/domain/portalTheme';
import { useMerchantStore } from '@/stores/merchant';
import { isApiRequestError } from '@/types/api';
import type { GovernanceAppealSummary } from '@/types/appeal';
import {
  formatCourtDisplayName,
  predictNextCourtCode,
  type CourtStatus,
  type CourtSummary,
} from '@/types/court';
import type { PriceRuleItem } from '@/types/pricing';
import type { ScheduleRuleItem } from '@/types/schedule';
import {
  SPORT_TYPE_LABEL_MAP,
  type MerchantVenueTargetStatus,
  type SportType,
  type VenueSummary,
} from '@/types/venue';

export type VenueWorkspaceTab = 'courts' | 'schedules' | 'pricing';

const VALID_TABS: VenueWorkspaceTab[] = ['courts', 'schedules', 'pricing'];

export const TARGET_STATUS_META: Record<
  MerchantVenueTargetStatus,
  { label: string; tone: 'primary' | 'warning' | 'danger'; impact: string }
> = {
  OPEN: {
    label: '开启营业',
    tone: 'primary',
    impact: '开启后该场馆将在消费端展示，用户可预约未来 7 天内已配排期与价格的场地。',
  },
  PAUSED: {
    label: '暂停营业',
    tone: 'warning',
    impact: '暂停后场馆仍保留在消费端展示，但暂不接受新预约下单；已确认订单不受影响。',
  },
  OFFLINE: {
    label: '下架场馆',
    tone: 'warning',
    impact: '下架后场馆将从消费端隐藏，不再接受任何新预约；后续可随时重新开启营业。',
  },
};

function parseHour(hhmm?: string | null): number | null {
  if (!hhmm || hhmm.length < 2) return null;
  const h = Number.parseInt(hhmm.slice(0, 2), 10);
  return Number.isFinite(h) ? h : null;
}

function normalizeTab(raw: unknown): VenueWorkspaceTab {
  if (typeof raw === 'string' && VALID_TABS.includes(raw as VenueWorkspaceTab)) {
    return raw as VenueWorkspaceTab;
  }
  return 'courts';
}

export function useMerchantVenueDetail() {
  const route = useRoute();
  const router = useRouter();
  const merchantStore = useMerchantStore();
  const toast = useAppToast();

  const venueId = computed(() => String(route.params.venueId || ''));

  const loadingVenue = ref(false);
  const venueError = ref('');
  const venue = ref<VenueSummary | null>(null);

  const loadingCourts = ref(false);
  const courtsError = ref('');
  const courts = ref<CourtSummary[]>([]);

  const pendingVenueAppeal = ref<GovernanceAppealSummary | null>(null);

  // Launch readiness strip real data
  const readinessLoading = ref(false);
  const weeklySchedules = ref<ScheduleRuleItem[]>([]);
  const schedulesReadinessLoaded = ref(false);
  const priceRules = ref<PriceRuleItem[]>([]);
  const pricingReadinessLoaded = ref(false);

  // Workspace tab synchronized with ?tab=
  const activeTab = ref<VenueWorkspaceTab>(normalizeTab(route.query.tab));

  // Courts filters
  const activeSportTab = ref<string>('ALL');
  const statusFilter = ref<CourtStatus | 'ALL'>('ALL');
  const creatingCourt = ref(false);

  // Venue edit drawer & appeal modal
  const venueDrawerOpen = ref(false);
  const appealModalOpen = ref(false);

  // Venue status confirm modal
  const statusUpdatingVenue = ref(false);
  const statusConfirmOpen = ref(false);
  const pendingTargetStatus = ref<MerchantVenueTargetStatus | null>(null);

  // Court edit modal
  const courtEditOpen = ref(false);
  const courtEditSubmitting = ref(false);
  const courtEditError = ref('');
  const courtFieldErrors = reactive<{ sportType: string; courtCode: string }>({
    sportType: '',
    courtCode: '',
  });
  const editingCourt = ref<CourtSummary | null>(null);
  const courtEditForm = reactive<{ sportType: SportType | ''; courtCode: string }>({
    sportType: '',
    courtCode: '',
  });

  // Court status confirm modal
  const statusUpdatingCourtId = ref<string | null>(null);
  const courtStatusConfirmOpen = ref(false);
  const pendingToggleCourt = ref<CourtSummary | null>(null);

  // Governance permissions
  const isMerchantDisabled = computed(() => merchantStore.isDisabled);
  const isForcedOffline = computed(() => venue.value?.venueStatus === 'FORCED_OFFLINE');
  const canWriteVenue = computed(() => Boolean(venue.value) && !isMerchantDisabled.value);
  const canWriteCourts = computed(
    () => Boolean(venue.value) && !isForcedOffline.value && !isMerchantDisabled.value,
  );
  const isPanelReadonly = computed(() => isForcedOffline.value || isMerchantDisabled.value);

  const activeCourtCount = computed(
    () => courts.value.filter((item) => item.courtStatus === 'ACTIVE').length,
  );
  const disabledCourtCount = computed(
    () => courts.value.filter((item) => item.courtStatus === 'DISABLED').length,
  );

  const sportTabItems = computed(() => {
    const supported = venue.value?.sportTypes ?? [];
    return supported.map((sport) => ({
      value: sport,
      label: SPORT_TYPE_LABEL_MAP[sport] ?? sport,
      count: courts.value.filter((c) => c.sportType === sport).length,
      nextCode: predictNextCourtCode(courts.value, sport),
    }));
  });

  const singleDirectSport = computed<SportType | null>(() => {
    const supported = venue.value?.sportTypes ?? [];
    if (supported.length === 1) {
      return supported[0] ?? null;
    }
    if (activeSportTab.value !== 'ALL' && supported.includes(activeSportTab.value as SportType)) {
      return activeSportTab.value as SportType;
    }
    return null;
  });

  const singleDirectNextCode = computed(() =>
    singleDirectSport.value ? predictNextCourtCode(courts.value, singleDirectSport.value) : '01',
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

  // Launch readiness calculations (100% real backend data)
  const hasConfiguredWeekly = computed(() => weeklySchedules.value.length === 7);
  const openWeekdayCount = computed(
    () => weeklySchedules.value.filter((item) => item.isOpen).length,
  );

  const unpricedOperatingHoursCount = computed(() => {
    if (!venue.value || !hasConfiguredWeekly.value || !pricingReadinessLoaded.value) {
      return 0;
    }
    const sports = venue.value.sportTypes;
    if (sports.length === 0) return 0;

    let missing = 0;
    for (const sport of sports) {
      const sportWeeklyRules = priceRules.value.filter(
        (r) =>
          r.priceScope === 'SPORT_TYPE' &&
          r.sportType === sport &&
          r.calendarScope === 'WEEKLY',
      );
      for (const sched of weeklySchedules.value) {
        if (!sched.isOpen) continue;
        const openH = parseHour(sched.openTime);
        const closeH = parseHour(sched.closeTime);
        if (openH === null || closeH === null || closeH <= openH) continue;

        const dayRules = sportWeeklyRules.filter((r) => r.weekday === sched.weekday);
        for (let h = openH; h < closeH; h += 1) {
          const covered = dayRules.some((r) => {
            const s = parseHour(r.startTime);
            const e = parseHour(r.endTime);
            return s !== null && e !== null && h >= s && h < e;
          });
          if (!covered) {
            missing += 1;
          }
        }
      }
    }
    return missing;
  });

  function setTab(nextTab: VenueWorkspaceTab): void {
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

  async function fetchVenue(): Promise<void> {
    if (!venueId.value) return;
    loadingVenue.value = true;
    venueError.value = '';
    try {
      let currentPage = 1;
      let found: VenueSummary | null = null;
      while (!found) {
        const result = await venueApi.listMyVenues({ page: currentPage, pageSize: 100 });
        found = result.items.find((item) => item.venueId === venueId.value) ?? null;
        if (found || currentPage * result.pageSize >= result.total || result.items.length === 0) {
          break;
        }
        currentPage += 1;
      }
      if (!found) {
        toast.error('未找到该场馆或当前商家无权访问');
        await router.replace('/merchant');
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
      venueError.value = isApiRequestError(error) ? error.message : '加载场馆基础信息失败，请重试';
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

  async function refreshReadiness(): Promise<void> {
    if (!venueId.value) return;
    readinessLoading.value = true;
    try {
      const [schedRes, priceRes] = await Promise.allSettled([
        scheduleApi.listVenueSchedules(venueId.value),
        pricingApi.listVenuePriceRules(venueId.value),
      ]);
      if (schedRes.status === 'fulfilled') {
        weeklySchedules.value = schedRes.value;
        schedulesReadinessLoaded.value = true;
      }
      if (priceRes.status === 'fulfilled') {
        priceRules.value = priceRes.value;
        pricingReadinessLoaded.value = true;
      }
    } finally {
      readinessLoading.value = false;
    }
  }

  async function fetchPendingVenueAppeal(): Promise<void> {
    if (!venue.value || venue.value.venueStatus !== 'FORCED_OFFLINE') {
      pendingVenueAppeal.value = null;
      return;
    }
    try {
      const page = await appealApi.listMyAppeals({
        targetType: 'VENUE',
        status: 'PENDING',
        page: 1,
        pageSize: 50,
      });
      pendingVenueAppeal.value =
        page.items.find((item) => item.venueId === venue.value?.venueId) ?? null;
    } catch {
      pendingVenueAppeal.value = null;
    }
  }

  async function refreshAll(): Promise<void> {
    await Promise.all([
      merchantStore.fetchMyMerchant(),
      fetchVenue(),
      fetchCourts(),
      refreshReadiness(),
    ]);
    await fetchPendingVenueAppeal();
  }

  // Venue status transitions
  function requestVenueStatusChange(targetStatus: MerchantVenueTargetStatus): void {
    if (!venue.value || statusUpdatingVenue.value || isForcedOffline.value || isMerchantDisabled.value) {
      return;
    }
    pendingTargetStatus.value = targetStatus;
    statusConfirmOpen.value = true;
  }

  async function confirmVenueStatusChange(): Promise<void> {
    if (!venue.value || !pendingTargetStatus.value || statusUpdatingVenue.value) return;
    const targetStatus = pendingTargetStatus.value;
    statusUpdatingVenue.value = true;
    try {
      venue.value = await venueApi.updateVenueStatus(venue.value.venueId, {
        venueStatus: targetStatus,
      });
      statusConfirmOpen.value = false;
      pendingTargetStatus.value = null;
      toast.success(`场馆已切换为「${TARGET_STATUS_META[targetStatus].label}」`);
    } catch (error) {
      toast.error(isApiRequestError(error) ? error.message : '更新场馆营业状态失败');
    } finally {
      statusUpdatingVenue.value = false;
    }
  }

  // Court CRUD
  async function handleCreateCourt(sportType: SportType): Promise<void> {
    if (!canWriteCourts.value || creatingCourt.value || !venue.value) return;
    creatingCourt.value = true;
    try {
      const created = await courtApi.createCourt(venue.value.venueId, { sportType });
      toast.success(`已新增 ${formatCourtDisplayName(created.sportType, created.courtCode)}`);
      await fetchCourts();
    } catch (error) {
      toast.error(isApiRequestError(error) ? error.message : '新增场地失败');
    } finally {
      creatingCourt.value = false;
    }
  }

  function openEditCourtModal(court: CourtSummary): void {
    if (!canWriteCourts.value) return;
    editingCourt.value = court;
    courtEditError.value = '';
    courtFieldErrors.sportType = '';
    courtFieldErrors.courtCode = '';
    courtEditForm.sportType = court.sportType;
    courtEditForm.courtCode = court.courtCode;
    courtEditOpen.value = true;
  }

  watch(
    () => courtEditForm.sportType,
    (newSport, oldSport) => {
      if (!editingCourt.value || !oldSport || newSport === oldSport) return;
      if (courtEditForm.courtCode === editingCourt.value.courtCode) {
        courtEditForm.courtCode = '';
      }
    },
  );

  async function submitCourtEdit(): Promise<void> {
    if (courtEditSubmitting.value || !venue.value || !editingCourt.value) return;
    courtEditError.value = '';
    courtFieldErrors.sportType = '';
    courtFieldErrors.courtCode = '';

    if (!courtEditForm.sportType) {
      courtFieldErrors.sportType = '请选择运动项目';
      return;
    }
    const trimmedCode = courtEditForm.courtCode.trim();
    if (trimmedCode.length > 48) {
      courtFieldErrors.courtCode = '场地编号长度不能超过 48 个字符';
      return;
    }

    courtEditSubmitting.value = true;
    try {
      const updated = await courtApi.updateCourt(
        venue.value.venueId,
        editingCourt.value.courtId,
        {
          sportType: courtEditForm.sportType as SportType,
          courtCode: trimmedCode || undefined,
        },
      );
      toast.success(`已更新为 ${formatCourtDisplayName(updated.sportType, updated.courtCode)}`);
      courtEditOpen.value = false;
      await fetchCourts();
    } catch (error) {
      courtEditError.value = isApiRequestError(error) ? error.message : '修改场地信息失败';
    } finally {
      courtEditSubmitting.value = false;
    }
  }

  function requestToggleCourtStatus(court: CourtSummary): void {
    if (!canWriteCourts.value || !venue.value || statusUpdatingCourtId.value) return;
    pendingToggleCourt.value = court;
    courtStatusConfirmOpen.value = true;
  }

  async function confirmToggleCourtStatus(): Promise<void> {
    if (!venue.value || !pendingToggleCourt.value || statusUpdatingCourtId.value) return;
    const court = pendingToggleCourt.value;
    const targetStatus: CourtStatus = court.courtStatus === 'ACTIVE' ? 'DISABLED' : 'ACTIVE';
    const actionText = targetStatus === 'DISABLED' ? '停用' : '启用';
    const displayName = formatCourtDisplayName(court.sportType, court.courtCode);

    statusUpdatingCourtId.value = court.courtId;
    try {
      await courtApi.updateCourtStatus(venue.value.venueId, court.courtId, {
        courtStatus: targetStatus,
      });
      courtStatusConfirmOpen.value = false;
      pendingToggleCourt.value = null;
      toast.success(`${displayName} 已${actionText}`);
      await fetchCourts();
    } catch (error) {
      toast.error(isApiRequestError(error) ? error.message : `${actionText}场地失败`);
    } finally {
      statusUpdatingCourtId.value = null;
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
    pendingVenueAppeal,
    readinessLoading,
    schedulesReadinessLoaded,
    pricingReadinessLoaded,
    hasConfiguredWeekly,
    openWeekdayCount,
    unpricedOperatingHoursCount,
    activeTab,
    setTab,
    activeSportTab,
    statusFilter,
    creatingCourt,
    venueDrawerOpen,
    appealModalOpen,
    statusUpdatingVenue,
    statusConfirmOpen,
    pendingTargetStatus,
    courtEditOpen,
    courtEditSubmitting,
    courtEditError,
    courtFieldErrors,
    editingCourt,
    courtEditForm,
    statusUpdatingCourtId,
    courtStatusConfirmOpen,
    pendingToggleCourt,
    isMerchantDisabled,
    isForcedOffline,
    canWriteVenue,
    canWriteCourts,
    isPanelReadonly,
    activeCourtCount,
    disabledCourtCount,
    sportTabItems,
    singleDirectSport,
    singleDirectNextCode,
    filteredCourts,
    fetchVenue,
    fetchCourts,
    refreshReadiness,
    fetchPendingVenueAppeal,
    refreshAll,
    requestVenueStatusChange,
    confirmVenueStatusChange,
    handleCreateCourt,
    openEditCourtModal,
    submitCourtEdit,
    requestToggleCourtStatus,
    confirmToggleCourtStatus,
  };
}

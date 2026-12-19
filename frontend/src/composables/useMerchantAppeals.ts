import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { appealApi } from '@/api/appeal';
import { venueApi } from '@/api/venue';
import type { SelectOption } from '@/components/ui/AppSelect.vue';
import type { AuditTimelineItem } from '@/components/v2/AuditTimeline.vue';
import { APPEAL_STATUS_SPEC } from '@/domain/statusRegistry';
import { useMerchantStore } from '@/stores/merchant';
import { isApiRequestError } from '@/types/api';
import type {
  AppealStatus,
  AppealTargetType,
  GovernanceAppealSummary,
} from '@/types/appeal';
import type { VenueSummary } from '@/types/venue';
import { formatDateTime } from '@/utils/formatters';

export const APPEAL_TARGET_OPTIONS: SelectOption[] = [
  { value: '', label: '全部申诉对象' },
  { value: 'MERCHANT', label: '商家主体停用申诉' },
  { value: 'VENUE', label: '场馆强制下架申诉' },
];

export const APPEAL_STATUS_OPTIONS: SelectOption[] = [
  { value: '', label: '全部申诉状态' },
  { value: 'PENDING', label: '待审核' },
  { value: 'APPROVED', label: '申诉已通过' },
  { value: 'REJECTED', label: '申诉已驳回' },
  { value: 'CLOSED', label: '已自动关闭' },
];

export function resolveAppealConclusionText(row: GovernanceAppealSummary): string {
  if (row.reviewReason?.trim()) {
    return row.reviewReason.trim();
  }
  if (row.appealStatus === 'CLOSED') {
    return '平台已直接恢复目标，系统自动关闭该申诉';
  }
  if (row.appealStatus === 'APPROVED') {
    return '平台已审核通过并联动恢复目标状态';
  }
  if (row.appealStatus === 'REJECTED') {
    return '平台已驳回本次申诉';
  }
  return '等待平台审核处理';
}

export function useMerchantAppeals() {
  const router = useRouter();
  const merchantStore = useMerchantStore();

  const loading = ref(false);
  const loadingVenues = ref(false);
  const errorMessage = ref('');
  const items = ref<GovernanceAppealSummary[]>([]);
  const page = ref(1);
  const pageSize = ref(10);
  const total = ref(0);
  const targetTypeFilter = ref<AppealTargetType | ''>('');
  const statusFilter = ref<AppealStatus | ''>('');

  const forcedOfflineVenues = ref<VenueSummary[]>([]);
  const pendingTargetKeys = ref<Set<string>>(new Set());

  // Appeal Submit Modal
  const appealModalOpen = ref(false);
  const modalTargetType = ref<AppealTargetType>('MERCHANT');
  const modalTargetName = ref('');
  const modalVenueId = ref<string | null>(null);
  const modalGovernanceReason = ref<string | null>(null);

  // Appeal Detail Drawer
  const detailDrawerOpen = ref(false);
  const selectedAppeal = ref<GovernanceAppealSummary | null>(null);

  const isMerchantDisabled = computed(() => merchantStore.isDisabled);
  const hasPendingMerchantAppeal = computed(() =>
    pendingTargetKeys.value.has(`MERCHANT:${merchantStore.profile?.merchantId ?? ''}`),
  );
  const hasActiveFilters = computed(() =>
    Boolean(targetTypeFilter.value || statusFilter.value),
  );

  function buildTargetKey(targetType: AppealTargetType, targetId: string): string {
    return `${targetType}:${targetId}`;
  }

  function hasPendingVenueAppeal(venueId: string): boolean {
    return pendingTargetKeys.value.has(buildTargetKey('VENUE', venueId));
  }

  async function fetchPendingTargetKeys(): Promise<void> {
    try {
      const res = await appealApi.listMyAppeals({
        status: 'PENDING',
        page: 1,
        pageSize: 100,
      });
      pendingTargetKeys.value = new Set(
        res.items.map((item) => buildTargetKey(item.targetType, item.targetId)),
      );
    } catch {
      pendingTargetKeys.value = new Set();
    }
  }

  async function fetchForcedOfflineVenues(): Promise<void> {
    loadingVenues.value = true;
    try {
      const collected: VenueSummary[] = [];
      let currentPage = 1;
      while (currentPage <= 20) {
        const result = await venueApi.listMyVenues({ page: currentPage, pageSize: 100 });
        collected.push(
          ...result.items.filter((venue) => venue.venueStatus === 'FORCED_OFFLINE'),
        );
        if (currentPage * result.pageSize >= result.total || result.items.length === 0) {
          break;
        }
        currentPage += 1;
      }
      forcedOfflineVenues.value = collected;
    } catch {
      forcedOfflineVenues.value = [];
    } finally {
      loadingVenues.value = false;
    }
  }

  async function fetchAppeals(): Promise<void> {
    loading.value = true;
    errorMessage.value = '';
    try {
      const result = await appealApi.listMyAppeals({
        page: page.value,
        pageSize: pageSize.value,
        targetType: targetTypeFilter.value,
        status: statusFilter.value,
      });
      items.value = result.items;
      total.value = result.total;
      page.value = result.page;
      pageSize.value = result.pageSize;
    } catch (error) {
      errorMessage.value = isApiRequestError(error)
        ? error.message
        : '加载治理申诉记录失败，请重试';
    } finally {
      loading.value = false;
    }
  }

  async function refreshAll(): Promise<void> {
    await Promise.all([
      merchantStore.fetchMyMerchant(true),
      fetchForcedOfflineVenues(),
      fetchPendingTargetKeys(),
      fetchAppeals(),
    ]);
  }

  function handleFilterChange(): void {
    page.value = 1;
    void fetchAppeals();
  }

  function handleResetFilters(): void {
    targetTypeFilter.value = '';
    statusFilter.value = '';
    page.value = 1;
    void fetchAppeals();
  }

  function handlePageChange(payload: { page: number; pageSize: number }): void {
    page.value = payload.page;
    pageSize.value = payload.pageSize;
    void fetchAppeals();
  }

  function openMerchantAppeal(): void {
    if (!merchantStore.profile) return;
    modalTargetType.value = 'MERCHANT';
    modalTargetName.value = merchantStore.profile.businessName;
    modalVenueId.value = null;
    modalGovernanceReason.value = merchantStore.profile.reviewReason ?? null;
    appealModalOpen.value = true;
  }

  function openVenueAppeal(venue: VenueSummary): void {
    modalTargetType.value = 'VENUE';
    modalTargetName.value = venue.venueName;
    modalVenueId.value = venue.venueId;
    modalGovernanceReason.value = venue.statusReason ?? null;
    appealModalOpen.value = true;
  }

  function canResubmitRejected(row: GovernanceAppealSummary): boolean {
    if (row.appealStatus !== 'REJECTED') return false;
    if (pendingTargetKeys.value.has(buildTargetKey(row.targetType, row.targetId))) {
      return false;
    }
    if (row.targetType === 'MERCHANT') return isMerchantDisabled.value;
    if (isMerchantDisabled.value) return false;
    return forcedOfflineVenues.value.some((v) => v.venueId === row.venueId);
  }

  function handleResubmitRejected(row: GovernanceAppealSummary): void {
    detailDrawerOpen.value = false;
    if (row.targetType === 'MERCHANT') {
      openMerchantAppeal();
      return;
    }
    const venue = forcedOfflineVenues.value.find((v) => v.venueId === row.venueId);
    if (venue) {
      openVenueAppeal(venue);
    }
  }

  function openAppealDetail(row: GovernanceAppealSummary): void {
    selectedAppeal.value = row;
    detailDrawerOpen.value = true;
  }

  const selectedAppealTimeline = computed<AuditTimelineItem[]>(() => {
    const row = selectedAppeal.value;
    if (!row) return [];
    const list: AuditTimelineItem[] = [];

    if (row.reasonSnapshot) {
      list.push({
        id: `gov-${row.appealId}`,
        title: row.targetType === 'MERCHANT' ? '商家主体被平台停用' : '场馆被平台强制下架',
        timestamp: '原治理原因快照',
        tone: 'danger',
        description: row.reasonSnapshot,
      });
    }

    list.push({
      id: `submit-${row.appealId}`,
      title: '商家提交整改申诉',
      timestamp: formatDateTime(row.createdAt),
      tone: 'info',
      description: row.appealContent,
      meta: [
        ...(row.contactName ? [{ label: '联系人', value: row.contactName }] : []),
        ...(row.contactPhone ? [{ label: '联系电话', value: row.contactPhone, mono: true }] : []),
      ],
    });

    if (row.appealStatus !== 'PENDING') {
      const spec = APPEAL_STATUS_SPEC[row.appealStatus];
      list.push({
        id: `review-${row.appealId}`,
        title:
          row.appealStatus === 'CLOSED'
            ? '系统联动自动关闭'
            : row.appealStatus === 'APPROVED'
              ? '平台审核通过'
              : '平台审核驳回',
        timestamp: formatDateTime(row.reviewedAt || row.updatedAt),
        tone: spec.tone,
        statusLabel: spec.label,
        description: resolveAppealConclusionText(row),
      });
    }

    return list;
  });

  function goToVenue(venueId: string): void {
    detailDrawerOpen.value = false;
    void router.push(`/merchant/venues/${venueId}`);
  }

  function handleAppealSubmitted(): void {
    void refreshAll();
  }

  onMounted(() => {
    void refreshAll();
  });

  return {
    merchantStore,
    loading,
    loadingVenues,
    errorMessage,
    items,
    page,
    pageSize,
    total,
    targetTypeFilter,
    statusFilter,
    forcedOfflineVenues,
    isMerchantDisabled,
    hasPendingMerchantAppeal,
    hasActiveFilters,
    appealModalOpen,
    modalTargetType,
    modalTargetName,
    modalVenueId,
    modalGovernanceReason,
    detailDrawerOpen,
    selectedAppeal,
    selectedAppealTimeline,
    hasPendingVenueAppeal,
    refreshAll,
    handleFilterChange,
    handleResetFilters,
    handlePageChange,
    openMerchantAppeal,
    openVenueAppeal,
    canResubmitRejected,
    handleResubmitRejected,
    openAppealDetail,
    goToVenue,
    handleAppealSubmitted,
  };
}

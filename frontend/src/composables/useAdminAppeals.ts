import { computed, onMounted, ref } from 'vue';
import { appealApi } from '@/api/appeal';
import { useAppToast } from '@/domain/portalTheme';
import { isApiRequestError } from '@/types/api';
import type {
  AppealReviewDecision,
  AppealStatus,
  AppealTargetType,
  GovernanceAppealSummary,
} from '@/types/appeal';

export function useAdminAppeals() {
  const toast = useAppToast();

  const loading = ref(false);
  const loadError = ref('');
  const items = ref<GovernanceAppealSummary[]>([]);
  const page = ref(1);
  const pageSize = ref(10);
  const total = ref(0);

  const targetTypeFilter = ref<AppealTargetType | ''>('');
  const statusFilter = ref<AppealStatus | ''>('PENDING');

  // Active selected appeal in Split Audit Workbench
  const selectedAppealId = ref<string | null>(null);

  // In-place arbitration form state
  const reviewReason = ref('');
  const reviewReasonError = ref('');
  const reviewSubmitError = ref('');
  const isConflictError = ref(false);
  const reviewSubmitting = ref(false);

  // Confirmation modal before final commit
  const confirmOpen = ref(false);
  const pendingDecision = ref<AppealReviewDecision>('APPROVE');

  // Unsaved draft switch guard
  const switchGuardOpen = ref(false);
  const pendingSelectId = ref<string | null>(null);

  const selectedAppeal = computed<GovernanceAppealSummary | null>(() => {
    if (!selectedAppealId.value) return items.value[0] ?? null;
    return (
      items.value.find((item) => item.appealId === selectedAppealId.value) ??
      items.value[0] ??
      null
    );
  });

  const hasUnsavedReason = computed(
    () =>
      selectedAppeal.value?.appealStatus === 'PENDING' &&
      reviewReason.value.trim().length > 0,
  );

  function resetDraft(): void {
    reviewReason.value = '';
    reviewReasonError.value = '';
    reviewSubmitError.value = '';
    isConflictError.value = false;
  }

  function applySelection(appealId: string): void {
    selectedAppealId.value = appealId;
    resetDraft();
  }

  function requestSelectAppeal(appealId: string): void {
    if (selectedAppeal.value?.appealId === appealId) return;
    if (hasUnsavedReason.value) {
      pendingSelectId.value = appealId;
      switchGuardOpen.value = true;
      return;
    }
    applySelection(appealId);
  }

  function confirmDiscardAndSwitch(): void {
    const target = pendingSelectId.value;
    switchGuardOpen.value = false;
    pendingSelectId.value = null;
    if (target) {
      applySelection(target);
    }
  }

  function moveSelection(delta: -1 | 1): void {
    if (items.value.length === 0) return;
    const currentIdx = items.value.findIndex(
      (item) => item.appealId === selectedAppeal.value?.appealId,
    );
    const nextIdx =
      currentIdx < 0
        ? 0
        : (currentIdx + delta + items.value.length) % items.value.length;
    const target = items.value[nextIdx];
    if (target) {
      requestSelectAppeal(target.appealId);
    }
  }

  async function fetchAppeals(): Promise<void> {
    loading.value = true;
    loadError.value = '';
    try {
      const result = await appealApi.listAdminAppeals({
        page: page.value,
        pageSize: pageSize.value,
        targetType: targetTypeFilter.value,
        status: statusFilter.value,
      });
      items.value = result.items;
      total.value = result.total;
      if (result.items.length === 0) {
        selectedAppealId.value = null;
        resetDraft();
      } else if (
        !selectedAppealId.value ||
        !result.items.some((item) => item.appealId === selectedAppealId.value)
      ) {
        applySelection(result.items[0]!.appealId);
      }
    } catch (error) {
      loadError.value = isApiRequestError(error)
        ? error.message
        : '加载平台治理申诉队列失败，请重试';
    } finally {
      loading.value = false;
    }
  }

  function setTargetTypeFilter(next: AppealTargetType | ''): void {
    if (targetTypeFilter.value === next) return;
    targetTypeFilter.value = next;
    page.value = 1;
    resetDraft();
    void fetchAppeals();
  }

  function setStatusFilter(next: AppealStatus | ''): void {
    if (statusFilter.value === next) return;
    statusFilter.value = next;
    page.value = 1;
    resetDraft();
    void fetchAppeals();
  }

  function handlePageChange(payload: { page: number; pageSize: number }): void {
    page.value = payload.page;
    pageSize.value = payload.pageSize;
    resetDraft();
    void fetchAppeals();
  }

  function requestSubmitDecision(decision: AppealReviewDecision): void {
    if (!selectedAppeal.value || selectedAppeal.value.appealStatus !== 'PENDING' || reviewSubmitting.value) {
      return;
    }
    reviewReasonError.value = '';
    reviewSubmitError.value = '';
    isConflictError.value = false;

    const trimmed = reviewReason.value.trim();
    if (!trimmed) {
      reviewReasonError.value = '请填写审核结论说明（必填，不可为空白字符）';
      return;
    }
    if (trimmed.length > 512) {
      reviewReasonError.value = '审核结论说明不能超过 512 个字符';
      return;
    }

    pendingDecision.value = decision;
    confirmOpen.value = true;
  }

  async function confirmSubmitDecision(): Promise<void> {
    const target = selectedAppeal.value;
    if (!target || reviewSubmitting.value) return;
    const trimmed = reviewReason.value.trim();
    if (!trimmed) {
      confirmOpen.value = false;
      reviewReasonError.value = '请填写审核结论说明';
      return;
    }

    reviewSubmitting.value = true;
    reviewSubmitError.value = '';
    isConflictError.value = false;
    try {
      await appealApi.reviewAppeal(target.appealId, {
        decision: pendingDecision.value,
        reason: trimmed,
      });
      confirmOpen.value = false;
      resetDraft();
      toast.success(
        pendingDecision.value === 'APPROVE'
          ? '申诉已通过，系统已同事务自动恢复目标状态'
          : '已驳回该申诉，原治理状态保持不变',
      );
      await fetchAppeals();
    } catch (error) {
      confirmOpen.value = false;
      if (isApiRequestError(error)) {
        isConflictError.value = error.status === 409;
        reviewSubmitError.value =
          error.status === 409
            ? `该申诉状态已变更（可能已被其他管理员处理或目标已直接恢复）：${error.message}`
            : error.message;
      } else {
        reviewSubmitError.value = '提交申诉审核失败，请稍后重试';
      }
    } finally {
      reviewSubmitting.value = false;
    }
  }

  async function copyContactPhone(phone?: string | null): Promise<void> {
    if (!phone) return;
    try {
      await navigator.clipboard.writeText(phone);
      toast.success('联系电话已复制');
    } catch {
      toast.info(`联系电话：${phone}`);
    }
  }

  onMounted(() => {
    void fetchAppeals();
  });

  return {
    loading,
    loadError,
    items,
    page,
    pageSize,
    total,
    targetTypeFilter,
    statusFilter,
    selectedAppeal,
    reviewReason,
    reviewReasonError,
    reviewSubmitError,
    isConflictError,
    reviewSubmitting,
    confirmOpen,
    pendingDecision,
    switchGuardOpen,
    fetchAppeals,
    setTargetTypeFilter,
    setStatusFilter,
    handlePageChange,
    requestSelectAppeal,
    confirmDiscardAndSwitch,
    moveSelection,
    requestSubmitDecision,
    confirmSubmitDecision,
    copyContactPhone,
  };
}

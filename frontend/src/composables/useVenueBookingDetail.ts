import { computed, onBeforeUnmount, ref, watch, type Ref } from 'vue';
import { useRouter } from 'vue-router';
import { bookingApi } from '@/api/booking';
import { venueApi } from '@/api/venue';
import { useAppToast } from '@/domain/portalTheme';
import { isApiRequestError } from '@/types/api';
import type {
  AvailabilitySlotItem,
  CourtAvailabilityItem,
  VenueAvailabilityResponse,
} from '@/types/availability';
import type { BookingCreateResult } from '@/types/booking';
import { formatCourtDisplayName } from '@/types/court';
import type { PublicVenueDetail } from '@/types/discovery';
import { WEEKDAY_LABEL_MAP, type ScheduleRuleItem } from '@/types/schedule';
import { SPORT_TYPE_LABEL_MAP, type SportType, type VenueStatus } from '@/types/venue';
import {
  addDaysToDateStr,
  buildUpcomingDateOptions,
  getIsoWeekdayFromDateStr,
  getVenueNowParts,
  resolveDateSchedule,
} from '@/utils/venueBookingView';

export interface SportSelectorItem {
  sportType: SportType;
  label: string;
  courtCount: number;
}

const MAX_CONTIGUOUS_SLOTS = 4;
const MAX_PENDING_POLL_ATTEMPTS = 10;
const REFRESH_ON_CONFLICT_CODES = new Set([
  'PRICE_CHANGED',
  'SLOT_ALREADY_OCCUPIED',
  'SLOT_EXPIRED',
  'SLOT_NO_PRICE',
  'VENUE_PAUSED',
  'VENUE_CLOSED',
  'VENUE_NOT_OPEN',
]);

export function useVenueBookingDetail(venueId: Ref<string>) {
  const router = useRouter();
  const toast = useAppToast();

  const loadingDetail = ref(false);
  const detailError = ref('');
  const loadingAvailability = ref(false);
  const availabilityError = ref('');

  const detail = ref<PublicVenueDetail | null>(null);
  const availability = ref<VenueAvailabilityResponse | null>(null);

  const selectedSportType = ref<SportType | null>(null);
  const selectedDate = ref<string>('');
  const selectedCourtId = ref<string | null>(null);
  const selectedSlotStarts = ref<string[]>([]);

  const submittingBooking = ref(false);
  const submitError = ref('');
  const unpaidLimitConflict = ref(false);

  const pendingModalOpen = ref(false);
  const pendingPolling = ref(false);
  const pendingPollCount = ref(0);
  const pendingStatusMessage = ref('');
  const pendingBookingResult = ref<BookingCreateResult | null>(null);

  let availabilityRequestSeq = 0;
  let cachedIdempotencySignature = '';
  let cachedIdempotencyKey = '';
  let pendingPollTimer: ReturnType<typeof setTimeout> | null = null;

  const venue = computed(() => detail.value?.venue ?? null);
  const detailCourts = computed(() => detail.value?.courts ?? []);
  const schedules = computed(() => detail.value?.schedules ?? []);
  const specialDates = computed(() => detail.value?.specialDates ?? []);

  const effectiveVenueStatus = computed<VenueStatus | undefined>(
    () => availability.value?.venueStatus ?? venue.value?.venueStatus,
  );
  const isPaused = computed(() => effectiveVenueStatus.value === 'PAUSED');

  const venueNow = computed(() => getVenueNowParts(venue.value?.zoneId || 'Asia/Shanghai'));
  const venueToday = computed(() => venueNow.value.dateStr);
  const maxViewableDate = computed(() => addDaysToDateStr(venueToday.value, 29));
  const maxOrderableDate = computed(() => addDaysToDateStr(venueToday.value, 6));
  const isBeyondBookingWindow = computed(
    () => Boolean(selectedDate.value) && selectedDate.value > maxOrderableDate.value,
  );

  const sportSelectorItems = computed<SportSelectorItem[]>(() =>
    (venue.value?.sportTypes ?? []).map((sportType) => ({
      sportType,
      label: SPORT_TYPE_LABEL_MAP[sportType] ?? sportType,
      courtCount: detailCourts.value.filter((court) => court.sportType === sportType).length,
    })),
  );

  const selectedSportLabel = computed(() =>
    selectedSportType.value
      ? (SPORT_TYPE_LABEL_MAP[selectedSportType.value] ?? selectedSportType.value)
      : '',
  );

  const sevenDayOptions = computed(() =>
    buildUpcomingDateOptions(venueToday.value, 7, schedules.value, specialDates.value),
  );

  const isSelectedDateInSevenDays = computed(() =>
    sevenDayOptions.value.some((item) => item.dateStr === selectedDate.value),
  );

  const selectedDateWeekdayLabel = computed(() => {
    if (!selectedDate.value) return '';
    return WEEKDAY_LABEL_MAP[getIsoWeekdayFromDateStr(selectedDate.value)] ?? '';
  });

  const selectedDateSchedule = computed(() => {
    if (availability.value && availability.value.businessDate === selectedDate.value) {
      const isSpecial = availability.value.isSpecialDate;
      const remark = availability.value.scheduleRemark?.trim() ?? '';
      return {
        isOpen: availability.value.isOpen,
        openTime: availability.value.openTime,
        closeTime: availability.value.closeTime,
        isSpecialDate: isSpecial,
        remark,
        closedReason: availability.value.isOpen
          ? ''
          : isSpecial
            ? remark
              ? `当日闭馆（${remark}）`
              : '当日特殊安排闭馆'
            : '常规休馆或未公布营业时间',
      };
    }
    if (selectedDate.value) {
      return resolveDateSchedule(selectedDate.value, schedules.value, specialDates.value);
    }
    return {
      isOpen: false,
      openTime: null,
      closeTime: null,
      isSpecialDate: false,
      remark: '',
      closedReason: '',
    };
  });

  const availabilityCourts = computed<CourtAvailabilityItem[]>(() => availability.value?.courts ?? []);

  const selectedCourtAvailability = computed<CourtAvailabilityItem | null>(() => {
    if (!selectedCourtId.value) return null;
    return availabilityCourts.value.find((c) => c.courtId === selectedCourtId.value) ?? null;
  });

  const selectedCourtDisplayName = computed(() =>
    selectedCourtAvailability.value
      ? formatCourtDisplayName(
          selectedCourtAvailability.value.sportType,
          selectedCourtAvailability.value.courtCode,
        )
      : '',
  );

  const selectedSlotsList = computed<AvailabilitySlotItem[]>(() => {
    if (!selectedCourtAvailability.value || selectedSlotStarts.value.length === 0) {
      return [];
    }
    const selectedSet = new Set(selectedSlotStarts.value);
    return selectedCourtAvailability.value.slots.filter(
      (slot) => slot.status === 'AVAILABLE' && selectedSet.has(slot.startTime),
    );
  });

  const selectedTotalAmount = computed(() => {
    let total = 0;
    for (const slot of selectedSlotsList.value) {
      if (slot.unitAmount !== null && slot.unitAmount !== undefined) {
        total += Number(slot.unitAmount);
      }
    }
    return Number(total.toFixed(2));
  });

  const selectedRangeText = computed(() => {
    const list = selectedSlotsList.value;
    if (list.length === 0) return '';
    const first = list[0];
    const last = list[list.length - 1];
    return first && last ? `${first.startTime}–${last.endTime}` : '';
  });

  const sortedSchedules = computed<ScheduleRuleItem[]>(() =>
    [...schedules.value].sort((a, b) => a.weekday - b.weekday),
  );

  const totalAvailableSlotsToday = computed(() =>
    availabilityCourts.value.reduce(
      (sum, c) => sum + c.slots.filter((s) => s.status === 'AVAILABLE').length,
      0,
    ),
  );

  const minAvailablePrice = computed<number | null>(() => {
    let min: number | null = null;
    for (const c of availabilityCourts.value) {
      for (const s of c.slots) {
        if (s.status === 'AVAILABLE' && s.unitAmount !== null && s.unitAmount !== undefined) {
          const val = Number(s.unitAmount);
          if (min === null || val < min) min = val;
        }
      }
    }
    return min;
  });

  const canSubmitBooking = computed(
    () =>
      !isPaused.value &&
      !isBeyondBookingWindow.value &&
      selectedDateSchedule.value.isOpen &&
      Boolean(selectedCourtAvailability.value) &&
      selectedSlotsList.value.length > 0 &&
      !loadingAvailability.value,
  );

  const bookingActionButtonText = computed(() => {
    if (isPaused.value) return '场馆暂停营业';
    if (isBeyondBookingWindow.value) return '仅开放未来 7 天预约';
    if (!selectedDateSchedule.value.isOpen) return '当日暂不营业';
    if (selectedSlotsList.value.length === 0) return '请选择预约时段';
    return '确认预约';
  });

  const locationText = computed(() => {
    if (!venue.value) return '';
    const parts = [venue.value.province, venue.value.city, venue.value.district].filter(
      (p): p is string => Boolean(p && p.trim()),
    );
    return [...new Set(parts)].join(' ');
  });

  function generateIdempotencyKey(): string {
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
      return `bk-${crypto.randomUUID()}`;
    }
    return `bk-${Date.now()}-${Math.random().toString(36).slice(2, 12)}`;
  }

  function resolveSubmitIdempotencyKey(signature: string): string {
    if (cachedIdempotencySignature !== signature || !cachedIdempotencyKey) {
      cachedIdempotencySignature = signature;
      cachedIdempotencyKey = generateIdempotencyKey();
    }
    return cachedIdempotencyKey;
  }

  function resetIdempotencyCache(): void {
    cachedIdempotencySignature = '';
    cachedIdempotencyKey = '';
  }

  function stopPendingPolling(): void {
    if (pendingPollTimer !== null) {
      clearTimeout(pendingPollTimer);
      pendingPollTimer = null;
    }
    pendingPolling.value = false;
  }

  function syncSelectionFromAvailability(): void {
    const list = availabilityCourts.value;
    if (list.length === 0) {
      selectedCourtId.value = null;
      selectedSlotStarts.value = [];
      return;
    }
    if (!selectedCourtId.value || !list.some((c) => c.courtId === selectedCourtId.value)) {
      selectedCourtId.value = list[0]?.courtId ?? null;
      selectedSlotStarts.value = [];
      return;
    }
    const currentCourt = list.find((c) => c.courtId === selectedCourtId.value);
    if (!currentCourt || selectedSlotStarts.value.length === 0) return;
    const availableSet = new Set(
      currentCourt.slots.filter((s) => s.status === 'AVAILABLE').map((s) => s.startTime),
    );
    if (selectedSlotStarts.value.some((start) => !availableSet.has(start))) {
      selectedSlotStarts.value = [];
    }
  }

  async function fetchAvailability(): Promise<void> {
    if (!venueId.value || !selectedDate.value || !selectedSportType.value) return;
    const requestId = ++availabilityRequestSeq;
    loadingAvailability.value = true;
    availabilityError.value = '';
    try {
      const result = await bookingApi.getVenueAvailability(venueId.value, {
        businessDate: selectedDate.value,
        sportType: selectedSportType.value,
      });
      if (requestId !== availabilityRequestSeq) return;
      availability.value = result;
      syncSelectionFromAvailability();
    } catch (error) {
      if (requestId !== availabilityRequestSeq) return;
      availability.value = null;
      selectedSlotStarts.value = [];
      availabilityError.value = isApiRequestError(error)
        ? error.message
        : '获取可预约时段失败，请稍后重试';
    } finally {
      if (requestId === availabilityRequestSeq) {
        loadingAvailability.value = false;
      }
    }
  }

  function initializeDefaults(): void {
    const sports = venue.value?.sportTypes ?? [];
    if (!selectedSportType.value || !sports.includes(selectedSportType.value)) {
      selectedSportType.value =
        sports.find((sport) => detailCourts.value.some((c) => c.sportType === sport)) ??
        sports[0] ??
        null;
    }
    if (
      !selectedDate.value ||
      selectedDate.value < venueToday.value ||
      selectedDate.value > maxViewableDate.value
    ) {
      selectedDate.value = venueToday.value;
    }
  }

  async function fetchPageData(): Promise<void> {
    if (!venueId.value) return;
    loadingDetail.value = true;
    detailError.value = '';
    try {
      detail.value = await venueApi.getPublicVenueDetail(venueId.value);
      initializeDefaults();
      await fetchAvailability();
    } catch (error) {
      detail.value = null;
      detailError.value = isApiRequestError(error)
        ? error.message
        : '场馆不存在、已下架或服务暂不可用';
    } finally {
      loadingDetail.value = false;
    }
  }

  function selectSport(sportType: SportType): void {
    if (selectedSportType.value === sportType) return;
    selectedSportType.value = sportType;
    selectedCourtId.value = null;
    selectedSlotStarts.value = [];
    submitError.value = '';
    unpaidLimitConflict.value = false;
    void fetchAvailability();
  }

  function selectDate(dateStr: string): void {
    if (!dateStr || dateStr < venueToday.value || dateStr > maxViewableDate.value) return;
    if (selectedDate.value === dateStr) return;
    selectedDate.value = dateStr;
    selectedSlotStarts.value = [];
    submitError.value = '';
    unpaidLimitConflict.value = false;
    void fetchAvailability();
  }

  function clearSelectedSlots(): void {
    selectedSlotStarts.value = [];
    submitError.value = '';
    unpaidLimitConflict.value = false;
  }

  /**
   * 2D Matrix Slot Selection Engine:
   * - Clicking another court's available slot switches active court & starts selection there.
   * - Clicking on same court expands left/right (max 4 consecutive hours), contracts edges,
   *   deselects single, or resets when non-adjacent.
   */
  function handleMatrixSlotClick(payload: {
    court: CourtAvailabilityItem;
    slot: AvailabilitySlotItem;
    index: number;
  }): void {
    const { court, slot, index } = payload;
    if (slot.status !== 'AVAILABLE' || isPaused.value || isBeyondBookingWindow.value) {
      return;
    }
    submitError.value = '';
    unpaidLimitConflict.value = false;

    if (selectedCourtId.value !== court.courtId) {
      const hadPrev = selectedSlotStarts.value.length > 0;
      selectedCourtId.value = court.courtId;
      selectedSlotStarts.value = [slot.startTime];
      if (hadPrev) {
        toast.info(
          `已切换至${formatCourtDisplayName(court.sportType, court.courtCode)}（单次预约仅限同一场地）`,
        );
      }
      return;
    }

    const current = selectedSlotStarts.value;
    if (current.length === 0) {
      selectedSlotStarts.value = [slot.startTime];
      return;
    }

    const firstIdx = court.slots.findIndex((item) => item.startTime === current[0]);
    const lastIdx = court.slots.findIndex(
      (item) => item.startTime === current[current.length - 1],
    );

    if (firstIdx < 0 || lastIdx < 0) {
      selectedSlotStarts.value = [slot.startTime];
      return;
    }

    if (index === firstIdx && firstIdx === lastIdx) {
      selectedSlotStarts.value = [];
      return;
    }

    if (index === firstIdx - 1) {
      if (current.length >= MAX_CONTIGUOUS_SLOTS) {
        toast.warning('单次预约最多连续选择 4 个小时');
        return;
      }
      selectedSlotStarts.value = [slot.startTime, ...current];
      return;
    }

    if (index === lastIdx + 1) {
      if (current.length >= MAX_CONTIGUOUS_SLOTS) {
        toast.warning('单次预约最多连续选择 4 个小时');
        return;
      }
      selectedSlotStarts.value = [...current, slot.startTime];
      return;
    }

    if (index === firstIdx) {
      selectedSlotStarts.value = current.slice(1);
      return;
    }

    if (index === lastIdx) {
      selectedSlotStarts.value = current.slice(0, -1);
      return;
    }

    selectedSlotStarts.value = [slot.startTime];
    toast.info('单次预约仅支持连续时段，已切换为所选时段');
  }

  async function pollPendingOnce(manual = false): Promise<void> {
    const bookingId = pendingBookingResult.value?.bookingId;
    if (!bookingId) {
      stopPendingPolling();
      return;
    }
    if (manual) stopPendingPolling();
    pendingPolling.value = true;
    try {
      const latest = await bookingApi.getBookingDetail(bookingId);
      if (pendingBookingResult.value) {
        pendingBookingResult.value = {
          ...pendingBookingResult.value,
          bookingStatus: latest.bookingStatus,
          orderId: latest.orderId ?? null,
          holdExpiresAt: latest.holdExpiresAt,
        };
      }

      if ((latest.bookingStatus === 'PENDING_PAYMENT' || latest.bookingStatus === 'CONFIRMED') && latest.orderId) {
        stopPendingPolling();
        pendingModalOpen.value = false;
        resetIdempotencyCache();
        toast.success(
          latest.bookingStatus === 'CONFIRMED'
            ? '预约已确认生效'
            : '订单已生成，请在 15 分钟内完成支付',
        );
        await router.push({ name: 'order-detail', params: { orderId: latest.orderId } });
        return;
      }

      if (
        latest.bookingStatus === 'CREATE_FAILED' ||
        latest.bookingStatus === 'CANCELLED' ||
        latest.bookingStatus === 'EXPIRED'
      ) {
        stopPendingPolling();
        pendingStatusMessage.value =
          latest.bookingStatus === 'CREATE_FAILED'
            ? '未能完成建单，已自动释放所选场地时段，请重新选择预约。'
            : '该预约已关闭，请重新选择时段。';
        resetIdempotencyCache();
        void fetchAvailability();
        return;
      }

      pendingPollCount.value += 1;
      if (!manual && pendingPollCount.value < MAX_PENDING_POLL_ATTEMPTS && pendingModalOpen.value) {
        pendingPollTimer = setTimeout(() => {
          void pollPendingOnce(false);
        }, 2000);
      } else {
        pendingPolling.value = false;
        pendingStatusMessage.value =
          '订单仍在确认中，您可以点击「立即刷新状态」或前往「我的预约」跟进结果。';
      }
    } catch (error) {
      pendingPolling.value = false;
      pendingStatusMessage.value = isApiRequestError(error)
        ? `${error.message}，可点击「立即刷新状态」重试`
        : '查询状态暂不可用，请稍后手动刷新或前往「我的预约」查看';
    }
  }

  async function submitBooking(): Promise<void> {
    if (submittingBooking.value || !canSubmitBooking.value || !selectedCourtAvailability.value) {
      return;
    }
    submittingBooking.value = true;
    submitError.value = '';
    unpaidLimitConflict.value = false;

    const slotStartAtUtcList = selectedSlotsList.value.map((slot) => slot.slotStartAtUtc);
    const signature = [
      venueId.value,
      selectedCourtAvailability.value.courtId,
      selectedDate.value,
      slotStartAtUtcList.join(','),
      selectedTotalAmount.value.toFixed(2),
    ].join('|');
    const idempotencyKey = resolveSubmitIdempotencyKey(signature);

    try {
      const outcome = await bookingApi.createBooking(
        {
          venueId: venueId.value,
          courtId: selectedCourtAvailability.value.courtId,
          businessDate: selectedDate.value,
          slotStartAtUtcList,
          expectedTotalAmount: selectedTotalAmount.value,
        },
        idempotencyKey,
      );

      if (!outcome.pendingOrder && outcome.result.orderId) {
        resetIdempotencyCache();
        toast.success('场地已锁定，请在 15 分钟内完成支付');
        await router.push({ name: 'order-detail', params: { orderId: outcome.result.orderId } });
        return;
      }

      pendingBookingResult.value = outcome.result;
      pendingPollCount.value = 0;
      pendingStatusMessage.value = '已为您暂时锁定场地，正在确认订单生成结果…';
      pendingModalOpen.value = true;
      stopPendingPolling();
      pendingPollTimer = setTimeout(() => {
        void pollPendingOnce(false);
      }, 1500);
    } catch (error) {
      if (isApiRequestError(error)) {
        submitError.value = error.message;
        if (error.code === 'PENDING_BOOKING_LIMIT_EXCEEDED') {
          unpaidLimitConflict.value = true;
          resetIdempotencyCache();
        } else if (
          REFRESH_ON_CONFLICT_CODES.has(error.code) ||
          error.code === 'BOOKING_ALREADY_FAILED'
        ) {
          resetIdempotencyCache();
          void fetchAvailability();
        } else if (error.code === 'IDEMPOTENCY_KEY_CONFLICT') {
          resetIdempotencyCache();
        }
      } else {
        submitError.value = '提交预约失败，请稍后重试';
      }
    } finally {
      submittingBooking.value = false;
    }
  }

  watch(
    () => venueId.value,
    () => {
      stopPendingPolling();
      pendingModalOpen.value = false;
      pendingBookingResult.value = null;
      resetIdempotencyCache();
      availabilityRequestSeq += 1;
      availability.value = null;
      availabilityError.value = '';
      submitError.value = '';
      unpaidLimitConflict.value = false;
      selectedSportType.value = null;
      selectedDate.value = '';
      selectedCourtId.value = null;
      selectedSlotStarts.value = [];
      void fetchPageData();
    },
    { immediate: true },
  );

  onBeforeUnmount(() => {
    stopPendingPolling();
  });

  return {
    loadingDetail,
    detailError,
    loadingAvailability,
    availabilityError,
    detail,
    venue,
    schedules,
    specialDates,
    sortedSchedules,
    effectiveVenueStatus,
    isPaused,
    venueToday,
    maxViewableDate,
    maxOrderableDate,
    isBeyondBookingWindow,
    sportSelectorItems,
    selectedSportType,
    selectedSportLabel,
    selectedDate,
    sevenDayOptions,
    isSelectedDateInSevenDays,
    selectedDateWeekdayLabel,
    selectedDateSchedule,
    availabilityCourts,
    selectedCourtId,
    selectedCourtAvailability,
    selectedCourtDisplayName,
    selectedSlotStarts,
    selectedSlotsList,
    selectedTotalAmount,
    selectedRangeText,
    totalAvailableSlotsToday,
    minAvailablePrice,
    canSubmitBooking,
    bookingActionButtonText,
    locationText,
    submittingBooking,
    submitError,
    unpaidLimitConflict,
    pendingModalOpen,
    pendingPolling,
    pendingStatusMessage,
    pendingBookingResult,
    fetchPageData,
    fetchAvailability,
    selectSport,
    selectDate,
    clearSelectedSlots,
    handleMatrixSlotClick,
    submitBooking,
    pollPendingOnce,
    stopPendingPolling,
  };
}

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import {
  ArrowLeft,
  Calendar,
  Clock,
  Location,
  Phone,
  Refresh,
} from '@element-plus/icons-vue';
import { bookingApi } from '@/api/booking';
import { venueApi } from '@/api/venue';
import { isApiRequestError } from '@/types/api';
import type {
  AvailabilitySlotItem,
  CourtAvailabilityItem,
  VenueAvailabilityResponse,
} from '@/types/availability';
import {
  BOOKING_STATUS_META,
  formatUtcSlotInVenueZone,
  type BookingCreateResult,
} from '@/types/booking';
import { formatCourtDisplayName } from '@/types/court';
import type { PublicVenueDetail } from '@/types/discovery';
import { formatBusinessDateWeekday } from '@/types/pricing';
import {
  WEEKDAY_LABEL_MAP,
  calculateHourlySlots,
  type ScheduleRuleItem,
  type SpecialDateRuleItem,
} from '@/types/schedule';
import { SPORT_TYPE_LABEL_MAP, type SportType, type VenueStatus } from '@/types/venue';
import { getSportCoverImage, getVenueCoverImage } from '@/utils/sportMedia';
import {
  addDaysToDateStr,
  buildUpcomingDateOptions,
  formatConsumerPrice,
  formatLocalCalendarDateStr,
  getIsoWeekdayFromDateStr,
  getSlotStatusDisplay,
  getVenueNowParts,
  resolveDateSchedule,
  summarizeCourtAvailabilityPrice,
  type CourtAvailabilityPriceSummary,
} from '@/utils/venueBookingView';

interface SportSelectorItem {
  sportType: SportType;
  label: string;
  courtCount: number;
}

interface CourtDisplayCardItem {
  court: CourtAvailabilityItem;
  displayName: string;
  priceSummary: CourtAvailabilityPriceSummary;
}

const route = useRoute();
const router = useRouter();

const venueId = computed(() => String(route.params.venueId || ''));

const loadingDetail = ref(false);
const loadingAvailability = ref(false);
const availabilityError = ref('');
const detail = ref<PublicVenueDetail | null>(null);
const availability = ref<VenueAvailabilityResponse | null>(null);

const selectedSportType = ref<SportType | null>(null);
const selectedDate = ref<string>('');
const selectedCourtId = ref<string | null>(null);
const selectedSlotStarts = ref<string[]>([]);
const expandedInfoNames = ref<string[]>([]);

const submittingBooking = ref(false);
const pendingDialogVisible = ref(false);
const pendingPolling = ref(false);
const pendingPollCount = ref(0);
const pendingStatusMessage = ref('');
const pendingBookingResult = ref<BookingCreateResult | null>(null);

let availabilityRequestSeq = 0;
let cachedIdempotencySignature = '';
let cachedIdempotencyKey = '';
let pendingPollTimer: ReturnType<typeof setTimeout> | null = null;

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

const venueStatusMeta: Partial<
  Record<VenueStatus, { label: string; type: 'success' | 'warning' | 'info' }>
> = {
  OPEN: { label: '营业中', type: 'success' },
  PAUSED: { label: '暂停营业', type: 'warning' },
};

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
const maxBookableDate = computed(() => addDaysToDateStr(venueToday.value, 29));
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
  if (!selectedDate.value) {
    return '';
  }
  const isoWeekday = getIsoWeekdayFromDateStr(selectedDate.value);
  return WEEKDAY_LABEL_MAP[isoWeekday] ?? '';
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

const courtCardItems = computed<CourtDisplayCardItem[]>(() =>
  availabilityCourts.value.map((court) => ({
    court,
    displayName: formatCourtDisplayName(court.sportType, court.courtCode),
    priceSummary: summarizeCourtAvailabilityPrice(
      court,
      selectedDateSchedule.value.isOpen,
      selectedDateSchedule.value.closedReason,
    ),
  })),
);

const selectedCourtAvailability = computed<CourtAvailabilityItem | null>(() => {
  if (!selectedCourtId.value) {
    return null;
  }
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

const currentCourtSlots = computed<AvailabilitySlotItem[]>(
  () => selectedCourtAvailability.value?.slots ?? [],
);

const selectedSlotsList = computed<AvailabilitySlotItem[]>(() => {
  if (selectedSlotStarts.value.length === 0) {
    return [];
  }
  const selectedSet = new Set(selectedSlotStarts.value);
  return currentCourtSlots.value.filter(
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
  if (list.length === 0) {
    return '';
  }
  const first = list[0];
  const last = list[list.length - 1];
  if (!first || !last) {
    return '';
  }
  return `${first.startTime} - ${last.endTime}`;
});

const sortedSchedules = computed<ScheduleRuleItem[]>(() =>
  [...schedules.value].sort((a, b) => a.weekday - b.weekday),
);

const openWeekdaysCount = computed(() => sortedSchedules.value.filter((s) => s.isOpen).length);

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
  if (isPaused.value) {
    return '场馆暂停营业，暂不可预约';
  }
  if (isBeyondBookingWindow.value) {
    return '仅开放未来一周内预约';
  }
  if (!selectedDateSchedule.value.isOpen) {
    return '当日暂不营业';
  }
  if (!selectedCourtAvailability.value) {
    return '请选择可用场地';
  }
  if (selectedSlotsList.value.length === 0) {
    return '请选择预约时段';
  }
  return '确认预约';
});

function formatLocation(): string {
  if (!venue.value) {
    return '';
  }
  return [venue.value.province, venue.value.city, venue.value.district].filter(Boolean).join(' / ');
}

function disableBeyondThirtyDays(date: Date): boolean {
  const dateStr = formatLocalCalendarDateStr(date);
  return dateStr < venueToday.value || dateStr > maxBookableDate.value;
}

function goBack(): void {
  void router.push({ name: 'venues' });
}

function syncCourtSelectionFromAvailability(): void {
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
  // 校验已选时段在新数据中仍处于 AVAILABLE
  const currentCourt = list.find((c) => c.courtId === selectedCourtId.value);
  if (!currentCourt || selectedSlotStarts.value.length === 0) {
    return;
  }
  const availableSet = new Set(
    currentCourt.slots.filter((s) => s.status === 'AVAILABLE').map((s) => s.startTime),
  );
  if (selectedSlotStarts.value.some((start) => !availableSet.has(start))) {
    selectedSlotStarts.value = [];
  }
}

async function fetchAvailability(): Promise<void> {
  if (!venueId.value || !selectedDate.value || !selectedSportType.value) {
    return;
  }
  const requestId = ++availabilityRequestSeq;
  loadingAvailability.value = true;
  availabilityError.value = '';
  try {
    const result = await bookingApi.getVenueAvailability(venueId.value, {
      businessDate: selectedDate.value,
      sportType: selectedSportType.value,
    });
    if (requestId !== availabilityRequestSeq) {
      return;
    }
    availability.value = result;
    syncCourtSelectionFromAvailability();
  } catch (error) {
    if (requestId !== availabilityRequestSeq) {
      return;
    }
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
    const preferred =
      sports.find((sport) => detailCourts.value.some((court) => court.sportType === sport)) ??
      sports[0] ??
      null;
    selectedSportType.value = preferred;
  }

  if (
    !selectedDate.value ||
    selectedDate.value < venueToday.value ||
    selectedDate.value > maxBookableDate.value
  ) {
    selectedDate.value = venueToday.value;
  }
}

async function fetchPageData(): Promise<void> {
  if (!venueId.value) {
    return;
  }
  loadingDetail.value = true;
  try {
    detail.value = await venueApi.getPublicVenueDetail(venueId.value);
    initializeDefaults();
    await fetchAvailability();
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '场馆不存在或暂未上架');
    await router.replace({ name: 'venues' });
  } finally {
    loadingDetail.value = false;
  }
}

function selectSport(sportType: SportType): void {
  if (selectedSportType.value === sportType) {
    return;
  }
  selectedSportType.value = sportType;
  selectedCourtId.value = null;
  selectedSlotStarts.value = [];
  void fetchAvailability();
}

function selectDate(dateStr: string): void {
  if (dateStr < venueToday.value || dateStr > maxBookableDate.value) {
    return;
  }
  if (selectedDate.value === dateStr) {
    return;
  }
  selectedDate.value = dateStr;
  selectedSlotStarts.value = [];
  void fetchAvailability();
}

function handleDatePickerChange(value: string | null): void {
  if (!value) {
    return;
  }
  selectDate(value);
}

function selectCourt(courtId: string): void {
  if (selectedCourtId.value === courtId) {
    return;
  }
  selectedCourtId.value = courtId;
  selectedSlotStarts.value = [];
}

function isSlotSelected(startTime: string): boolean {
  return selectedSlotStarts.value.includes(startTime);
}

function clearSelectedSlots(): void {
  selectedSlotStarts.value = [];
}

function handleSlotClick(slot: AvailabilitySlotItem, index: number): void {
  if (slot.status !== 'AVAILABLE' || isPaused.value || isBeyondBookingWindow.value) {
    return;
  }

  const current = selectedSlotStarts.value;
  if (current.length === 0) {
    selectedSlotStarts.value = [slot.startTime];
    return;
  }

  const firstStart = current[0];
  const lastStart = current[current.length - 1];
  const firstIdx = currentCourtSlots.value.findIndex((item) => item.startTime === firstStart);
  const lastIdx = currentCourtSlots.value.findIndex((item) => item.startTime === lastStart);

  if (firstIdx < 0 || lastIdx < 0) {
    selectedSlotStarts.value = [slot.startTime];
    return;
  }

  // 点击单选本身 -> 取消选中
  if (index === firstIdx && firstIdx === lastIdx) {
    selectedSlotStarts.value = [];
    return;
  }

  // 紧邻左边界 -> 向左扩选
  if (index === firstIdx - 1) {
    if (current.length >= MAX_CONTIGUOUS_SLOTS) {
      ElMessage.warning('单次预约最多连续选择 4 小时');
      return;
    }
    selectedSlotStarts.value = [slot.startTime, ...current];
    return;
  }

  // 紧邻右边界 -> 向右扩选
  if (index === lastIdx + 1) {
    if (current.length >= MAX_CONTIGUOUS_SLOTS) {
      ElMessage.warning('单次预约最多连续选择 4 小时');
      return;
    }
    selectedSlotStarts.value = [...current, slot.startTime];
    return;
  }

  // 点击左端 -> 收缩左端
  if (index === firstIdx) {
    selectedSlotStarts.value = current.slice(1);
    return;
  }

  // 点击右端 -> 收缩右端
  if (index === lastIdx) {
    selectedSlotStarts.value = current.slice(0, -1);
    return;
  }

  // 点击非相邻时段或连续区间中间时段 -> 重置为本次点击时段
  selectedSlotStarts.value = [slot.startTime];
  ElMessage.info('单次预约仅支持同一场地连续时段，已为您切换为所选时段');
}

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

async function pollPendingOnce(manual = false): Promise<void> {
  const bookingId = pendingBookingResult.value?.bookingId;
  if (!bookingId) {
    stopPendingPolling();
    return;
  }
  if (manual) {
    stopPendingPolling();
  }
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

    if (latest.bookingStatus === 'PENDING_PAYMENT' && latest.orderId) {
      stopPendingPolling();
      pendingDialogVisible.value = false;
      resetIdempotencyCache();
      ElMessage.success('订单已确认生成，正在前往待支付页面');
      await router.push({ name: 'order-detail', params: { orderId: latest.orderId } });
      return;
    }

    if (latest.bookingStatus === 'CONFIRMED' && latest.orderId) {
      stopPendingPolling();
      pendingDialogVisible.value = false;
      resetIdempotencyCache();
      ElMessage.success('预约已确认生效');
      await router.push({ name: 'order-detail', params: { orderId: latest.orderId } });
      return;
    }

    if (latest.bookingStatus === 'CREATE_FAILED') {
      stopPendingPolling();
      pendingStatusMessage.value = '未能完成下单，已释放所选时段，请重新发起预约。';
      resetIdempotencyCache();
      void fetchAvailability();
      return;
    }

    if (latest.bookingStatus === 'CANCELLED' || latest.bookingStatus === 'EXPIRED') {
      stopPendingPolling();
      pendingStatusMessage.value = '该预约已关闭，请重新选择时段。';
      resetIdempotencyCache();
      void fetchAvailability();
      return;
    }

    pendingPollCount.value += 1;
    if (!manual && pendingPollCount.value < MAX_PENDING_POLL_ATTEMPTS && pendingDialogVisible.value) {
      pendingPollTimer = setTimeout(() => {
        void pollPendingOnce(false);
      }, 2000);
    } else {
      pendingPolling.value = false;
      pendingStatusMessage.value = '订单仍在确认中，您可以点击“立即刷新”或前往「我的预约」查看结果。';
    }
  } catch (error) {
    pendingPolling.value = false;
    pendingStatusMessage.value = isApiRequestError(error)
      ? `${error.message}，可点击“立即刷新状态”重试`
      : '查询状态暂不可用，请稍后手动刷新或前往「我的预约」查看';
  }
}

async function handleCreateBooking(): Promise<void> {
  if (submittingBooking.value || !canSubmitBooking.value || !selectedCourtAvailability.value) {
    return;
  }

  const slotStartAtUtcList = selectedSlotsList.value.map((slot) => slot.slotStartAtUtc);
  const signature = [
    venueId.value,
    selectedCourtAvailability.value.courtId,
    selectedDate.value,
    slotStartAtUtcList.join(','),
    selectedTotalAmount.value.toFixed(2),
  ].join('|');
  const idempotencyKey = resolveSubmitIdempotencyKey(signature);

  submittingBooking.value = true;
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
      ElMessage.success('场地已锁定，请在 15 分钟内完成支付');
      await router.push({ name: 'order-detail', params: { orderId: outcome.result.orderId } });
      return;
    }

    pendingBookingResult.value = outcome.result;
    pendingPollCount.value = 0;
    pendingStatusMessage.value = '已为您暂时锁定场地，正在生成订单...';
    pendingDialogVisible.value = true;
    stopPendingPolling();
    pendingPollTimer = setTimeout(() => {
      void pollPendingOnce(false);
    }, 1500);
  } catch (error) {
    if (isApiRequestError(error)) {
      ElMessage.error(error.message);
      if (REFRESH_ON_CONFLICT_CODES.has(error.code) || error.code === 'BOOKING_ALREADY_FAILED') {
        resetIdempotencyCache();
        void fetchAvailability();
      } else if (error.code === 'IDEMPOTENCY_KEY_CONFLICT') {
        resetIdempotencyCache();
      }
    } else {
      ElMessage.error('提交预约失败，请稍后重试');
    }
  } finally {
    submittingBooking.value = false;
  }
}

function goToMyBookings(): void {
  stopPendingPolling();
  pendingDialogVisible.value = false;
  void router.push({ name: 'bookings' });
}

watch(
  () => venueId.value,
  () => {
    stopPendingPolling();
    pendingDialogVisible.value = false;
    pendingBookingResult.value = null;
    resetIdempotencyCache();
    availabilityRequestSeq += 1;
    availability.value = null;
    availabilityError.value = '';
    selectedSportType.value = null;
    selectedDate.value = '';
    selectedCourtId.value = null;
    selectedSlotStarts.value = [];
    expandedInfoNames.value = [];
    void fetchPageData();
  },
);

onMounted(() => {
  void fetchPageData();
});

onBeforeUnmount(() => {
  stopPendingPolling();
});
</script>

<template>
  <div class="venue-booking-detail-page">
    <div class="top-nav-bar">
      <el-button link :icon="ArrowLeft" class="back-btn" @click="goBack">
        返回找场馆
      </el-button>
      <el-button
        :loading="loadingDetail || loadingAvailability"
        :icon="Refresh"
        @click="fetchPageData"
      >
        刷新场次
      </el-button>
    </div>

    <!-- 1. 场馆画报头图卡 + 运动项目选择 -->
    <section v-loading="loadingDetail" class="svp-surface-card venue-hero-card">
      <template v-if="venue">
        <div class="hero-top">
          <div class="hero-cover-box">
            <img
              :src="selectedSportType ? getSportCoverImage(selectedSportType) : getVenueCoverImage(venue.sportTypes)"
              :alt="venue.venueName"
              class="hero-cover-img"
            />
          </div>

          <div class="hero-main">
            <div class="hero-title-row">
              <h1 class="venue-title">{{ venue.venueName }}</h1>
              <el-tag
                size="small"
                :type="venueStatusMeta[effectiveVenueStatus ?? venue.venueStatus]?.type ?? 'info'"
                effect="light"
              >
                {{
                  venueStatusMeta[effectiveVenueStatus ?? venue.venueStatus]?.label ??
                  venue.venueStatus
                }}
              </el-tag>
            </div>

            <div class="hero-meta-row">
              <span class="meta-item">
                <el-icon><Location /></el-icon>
                <span>{{ formatLocation() }} · {{ venue.address }}</span>
              </span>
              <span class="meta-item">
                <el-icon><Phone /></el-icon>
                <span class="mono-text">{{ venue.contactPhone }}</span>
              </span>
            </div>

            <p v-if="venue.description" class="venue-desc">{{ venue.description }}</p>

            <div class="hero-sport-bar">
              <span class="sport-bar-label">运动项目</span>
              <div class="sport-pills">
                <button
                  v-for="item in sportSelectorItems"
                  :key="item.sportType"
                  type="button"
                  class="sport-pill"
                  :class="{ 'is-active': selectedSportType === item.sportType }"
                  @click="selectSport(item.sportType)"
                >
                  <span>{{ item.label }}</span>
                  <span class="pill-count">{{ item.courtCount }} 块场地</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      </template>
    </section>

    <!-- 暂停营业提示 -->
    <el-alert
      v-if="venue && isPaused"
      type="warning"
      show-icon
      :closable="false"
      title="该场馆当前处于「暂停营业」状态，仅支持查看场地与价格信息，禁止发起预约。"
    />

    <!-- 2. 主预约工作区：选择日期 -> 选择场地 -> 点选当天连续时段 -->
    <section v-if="detail && selectedSportType" class="svp-surface-card booking-workspace-card">
      <!-- Step 1: 日期栏（未来7天 + 30天日历入口） -->
      <div class="workspace-block">
        <div class="block-header">
          <div>
            <h2 class="block-title">
              <span class="step-num mono-text">01</span>
              <span>选择预约日期</span>
            </h2>
            <p class="block-subtitle">
              支持查看未来 30 天排期与价格，可在线预约未来 7 天内的场次
            </p>
          </div>

          <div class="calendar-picker-wrap">
            <el-date-picker
              :model-value="selectedDate"
              type="date"
              value-format="YYYY-MM-DD"
              :clearable="false"
              :editable="false"
              :disabled-date="disableBeyondThirtyDays"
              placeholder="选择未来 30 天日期"
              style="width: 190px"
              @update:model-value="handleDatePickerChange"
            />
          </div>
        </div>

        <div class="date-strip">
          <button
            v-for="item in sevenDayOptions"
            :key="item.dateStr"
            type="button"
            class="date-card"
            :class="{
              'is-active': selectedDate === item.dateStr,
              'is-closed': !item.isOpen,
            }"
            @click="selectDate(item.dateStr)"
          >
            <div class="date-card-top">
              <span class="date-relative">{{ item.relativeLabel }}</span>
              <span
                v-if="item.isSpecialDate"
                class="special-dot"
                title="该日存在特殊营业或闭馆安排"
              />
            </div>
            <div class="date-short mono-text">{{ item.shortDate }}</div>
            <div class="date-hours" :class="{ 'is-closed': !item.isOpen }">
              {{ item.hoursText }}
            </div>
          </button>
        </div>

        <div v-if="!isSelectedDateInSevenDays && selectedDate" class="far-date-banner">
          <span>
            当前已选远期日期：
            <strong class="mono-text">{{ selectedDate }}</strong>
            （{{ selectedDateWeekdayLabel }}）·
            {{
              selectedDateSchedule.isOpen &&
              selectedDateSchedule.openTime &&
              selectedDateSchedule.closeTime
                ? `营业 ${selectedDateSchedule.openTime}-${selectedDateSchedule.closeTime}`
                : selectedDateSchedule.closedReason
            }}
          </span>
          <el-button link type="primary" @click="selectDate(venueToday)">回到今天</el-button>
        </div>

        <div v-if="selectedDateSchedule.isSpecialDate" class="special-date-note">
          <el-tag
            size="small"
            :type="selectedDateSchedule.isOpen ? 'success' : 'danger'"
            effect="plain"
          >
            {{ selectedDateSchedule.isOpen ? '特殊营业日' : '特殊闭馆日' }}
          </el-tag>
          <span>
            {{
              selectedDateSchedule.remark ||
              (selectedDateSchedule.isOpen ? '当日营业时间已按特殊安排调整' : '当日暂停对外开放')
            }}
          </span>
        </div>
      </div>

      <div class="workspace-divider" />

      <!-- Step 2: 按运动类型展示启用中场地 -->
      <div class="workspace-block">
        <div class="block-header">
          <div>
            <h2 class="block-title">
              <span class="step-num mono-text">02</span>
              <span>选择{{ selectedSportLabel }}场地</span>
            </h2>
            <p class="block-subtitle">
              共 {{ courtCardItems.length }} 块场地开放，点击切换不同场地查看当天实时报价与空位
            </p>
          </div>
        </div>

        <el-alert
          v-if="availabilityError"
          type="error"
          show-icon
          :closable="false"
          :title="availabilityError"
        >
          <template #default>
            <el-button link type="primary" @click="fetchAvailability">点击重试</el-button>
          </template>
        </el-alert>

        <div v-loading="loadingAvailability" class="court-selector-wrap">
          <el-empty
            v-if="!loadingAvailability && !availabilityError && courtCardItems.length === 0"
            :image-size="64"
            :description="`该场馆暂无可用的${selectedSportLabel}场地`"
          />

          <div v-else-if="courtCardItems.length > 0" class="court-selector-grid">
            <button
              v-for="item in courtCardItems"
              :key="item.court.courtId"
              type="button"
              class="court-select-card"
              :class="{ 'is-active': selectedCourtId === item.court.courtId }"
              @click="selectCourt(item.court.courtId)"
            >
              <div class="court-select-top">
                <span class="court-select-name">{{ item.displayName }}</span>
                <span
                  class="court-avail-tag"
                  :class="{ 'is-zero': item.priceSummary.availableCount === 0 }"
                >
                  {{
                    isPaused
                      ? '暂停营业'
                      : !selectedDateSchedule.isOpen
                        ? '休馆'
                        : item.priceSummary.availableCount > 0
                          ? `可约 ${item.priceSummary.availableCount} 场`
                          : '无可用'
                  }}
                </span>
              </div>
              <div
                class="court-daily-price mono-text"
                :class="{ 'is-muted': item.priceSummary.minPrice === null }"
              >
                {{ item.priceSummary.label }}
              </div>
            </button>
          </div>
        </div>
      </div>

      <div class="workspace-divider" />

      <!-- Step 3: 选中场地当天实时时段、价格与连续多选 -->
      <div class="workspace-block">
        <div class="block-header">
          <div>
            <div class="slot-title-row">
              <h2 class="block-title">
                <span class="step-num mono-text">03</span>
                <span>
                  {{
                    selectedCourtDisplayName
                      ? `${selectedCourtDisplayName} · 选择时段`
                      : '选择预约时段'
                  }}
                </span>
              </h2>
              <el-tag v-if="selectedDate" size="small" effect="plain" class="mono-text">
                {{ selectedDate }} {{ selectedDateWeekdayLabel }}
              </el-tag>
            </div>
            <p class="block-subtitle">
              点选「可预约」时段支持同场地连续多选（单次最多 4 小时，再次点击首尾时段可取消）
            </p>
          </div>

          <div class="slot-legend" aria-label="时段状态图例">
            <span class="legend-item">
              <span class="legend-dot is-available" />
              <span>可预约</span>
            </span>
            <span class="legend-item">
              <span class="legend-dot is-selected" />
              <span>已选中</span>
            </span>
            <span class="legend-item">
              <span class="legend-dot is-booked" />
              <span>已约满</span>
            </span>
            <span class="legend-item">
              <span class="legend-dot is-unavailable" />
              <span>不可预约</span>
            </span>
          </div>
        </div>

        <div v-loading="loadingAvailability" class="slots-area-wrap">
          <el-alert
            v-if="isBeyondBookingWindow && selectedDateSchedule.isOpen"
            type="info"
            :closable="false"
            show-icon
            style="margin-bottom: 12px"
            :title="`当前仅支持查看未来 29 天内的排期与价格；实际仅开放未来一周内（${venueToday} 至 ${maxOrderableDate}）的场地预约。`"
          />

          <el-empty
            v-if="!loadingAvailability && !selectedCourtAvailability"
            :image-size="64"
            description="请先在上方选择一块可用场地"
          />

          <el-empty
            v-else-if="!loadingAvailability && !selectedDateSchedule.isOpen"
            :image-size="64"
            :description="`${selectedDate}（${selectedDateWeekdayLabel}）${selectedDateSchedule.closedReason}，当日暂不开放预约`"
          />

          <div v-else-if="currentCourtSlots.length > 0" class="slots-grid">
            <button
              v-for="(slot, index) in currentCourtSlots"
              :key="slot.startTime"
              type="button"
              class="slot-card"
              :class="{
                'is-available': slot.status === 'AVAILABLE',
                'is-selected': isSlotSelected(slot.startTime),
                'is-booked': slot.status === 'BOOKED',
                'is-unavailable': slot.status === 'UNAVAILABLE',
              }"
              :disabled="slot.status !== 'AVAILABLE' || isPaused || isBeyondBookingWindow"
              @click="handleSlotClick(slot, index)"
            >
              <div class="slot-time mono-text">{{ slot.startTime }} - {{ slot.endTime }}</div>
              <div class="slot-price mono-text" :class="{ 'is-empty': slot.unitAmount === null }">
                {{
                  slot.unitAmount !== null ? formatConsumerPrice(slot.unitAmount) : '暂未定价'
                }}
              </div>
              <div class="slot-status-row">
                <span class="slot-status-badge">
                  {{
                    isSlotSelected(slot.startTime)
                      ? '已选中'
                      : getSlotStatusDisplay(slot.status, slot.unavailableReason).badge
                  }}
                </span>
                <span
                  v-if="slot.status === 'UNAVAILABLE'"
                  class="slot-reason"
                >
                  {{ getSlotStatusDisplay(slot.status, slot.unavailableReason).reasonText }}
                </span>
              </div>
            </button>
          </div>
        </div>

        <!-- 底部实时汇总与待接入下单栏 -->
        <div class="booking-footer-bar">
          <div class="booking-summary-left">
            <div v-if="selectedSlotsList.length > 0" class="selected-summary-main">
              <div class="summary-title-line">
                <el-icon><Calendar /></el-icon>
                <span>
                  已选：<strong>{{ selectedCourtDisplayName }}</strong> ·
                  <span class="mono-text">{{ selectedDate }}</span>
                  （{{ selectedDateWeekdayLabel }}）
                  <strong class="mono-text range-highlight">{{ selectedRangeText }}</strong>
                  （共 {{ selectedSlotsList.length }} 小时）
                </span>
                <el-button link type="info" @click="clearSelectedSlots">清空</el-button>
              </div>
              <div class="summary-total-line">
                预计金额合计：
                <span class="total-amount mono-text">
                  {{ formatConsumerPrice(selectedTotalAmount) }}
                </span>
              </div>
            </div>

            <div v-else class="booking-empty-summary">
              <el-icon><Calendar /></el-icon>
              <span>
                <template v-if="isPaused">当前场馆暂停营业，禁止预约</template>
                <template v-else-if="isBeyondBookingWindow">
                  仅开放未来一周内（{{ venueToday }} 至 {{ maxOrderableDate }}）预约，当前日期仅供查看排期与价格
                </template>
                <template v-else-if="!selectedDateSchedule.isOpen">当前所选日期不营业</template>
                <template v-else>请在上方点选「可预约」的连续时段</template>
              </span>
            </div>
          </div>

          <el-button
            type="primary"
            size="large"
            :disabled="!canSubmitBooking"
            :loading="submittingBooking"
            @click="handleCreateBooking"
          >
            {{ bookingActionButtonText }}
          </el-button>
        </div>
      </div>
    </section>

    <!-- 3. 常规营业时间与特殊日期安排（可展开信息区，默认折叠） -->
    <section v-if="detail" class="svp-surface-card info-collapse-card">
      <el-collapse v-model="expandedInfoNames">
        <el-collapse-item name="hours">
          <template #title>
            <div class="collapse-title-bar">
              <div class="collapse-title-left">
                <el-icon><Clock /></el-icon>
                <span class="collapse-heading">营业时间与特殊日期安排</span>
              </div>
              <div class="collapse-summary-tags">
                <el-tag size="small" type="info" effect="plain">
                  常规每周营业 {{ openWeekdaysCount }} 天
                </el-tag>
                <el-tag v-if="specialDates.length > 0" size="small" type="warning" effect="plain">
                  近期 {{ specialDates.length }} 条特殊安排
                </el-tag>
              </div>
            </div>
          </template>

          <div class="collapse-body">
            <div class="hours-section">
              <h3 class="sub-info-title">常规每周营业时间</h3>
              <el-empty
                v-if="sortedSchedules.length === 0"
                :image-size="56"
                description="该场馆暂未公布常规营业时间"
              />
              <div v-else class="weekly-hours-grid">
                <div
                  v-for="item in sortedSchedules"
                  :key="item.scheduleId"
                  class="weekly-hour-item"
                  :class="{ 'is-closed': !item.isOpen }"
                >
                  <span class="weekly-day-label">
                    {{ WEEKDAY_LABEL_MAP[item.weekday] ?? `星期${item.weekday}` }}
                  </span>
                  <span v-if="item.isOpen" class="weekly-time-range mono-text">
                    {{ item.openTime }} - {{ item.closeTime }}
                    <span class="weekly-slots-count">
                      （{{ calculateHourlySlots(item.openTime, item.closeTime) }}h）
                    </span>
                  </span>
                  <span v-else class="weekly-closed-text">休息</span>
                </div>
              </div>
            </div>

            <div class="hours-section">
              <h3 class="sub-info-title">近期与未来特殊日期安排</h3>
              <el-empty
                v-if="specialDates.length === 0"
                :image-size="56"
                description="近期暂无特殊日期调休或闭馆安排"
              />
              <el-table v-else :data="specialDates" stripe style="width: 100%">
                <el-table-column label="日期" width="190">
                  <template #default="{ row }">
                    <div class="special-date-cell">
                      <span class="mono-text">
                        {{ (row as SpecialDateRuleItem).businessDate }}
                      </span>
                      <el-tag
                        v-if="formatBusinessDateWeekday((row as SpecialDateRuleItem).businessDate)"
                        size="small"
                        type="info"
                        effect="plain"
                      >
                        {{ formatBusinessDateWeekday((row as SpecialDateRuleItem).businessDate) }}
                      </el-tag>
                    </div>
                  </template>
                </el-table-column>

                <el-table-column label="安排" width="120">
                  <template #default="{ row }">
                    <el-tag
                      size="small"
                      :type="(row as SpecialDateRuleItem).isOpen ? 'success' : 'danger'"
                      effect="light"
                    >
                      {{ (row as SpecialDateRuleItem).isOpen ? '特例营业' : '当日闭馆' }}
                    </el-tag>
                  </template>
                </el-table-column>

                <el-table-column label="营业时段" width="160">
                  <template #default="{ row }">
                    <span v-if="(row as SpecialDateRuleItem).isOpen" class="mono-text">
                      {{ (row as SpecialDateRuleItem).openTime }} -
                      {{ (row as SpecialDateRuleItem).closeTime }}
                    </span>
                    <span v-else class="muted-text">全天闭馆</span>
                  </template>
                </el-table-column>

                <el-table-column label="说明" min-width="180">
                  <template #default="{ row }">
                    <span>{{ (row as SpecialDateRuleItem).remark || '-' }}</span>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </div>
        </el-collapse-item>
      </el-collapse>
    </section>

    <!-- 202 处理中订单确认弹窗 -->
    <el-dialog
      v-model="pendingDialogVisible"
      title="正在确认预约订单"
      width="480px"
      :close-on-click-modal="false"
      @close="stopPendingPolling"
    >
      <div v-if="pendingBookingResult" class="pending-dialog-body">
        <el-alert
          :type="pendingBookingResult.bookingStatus === 'CREATE_FAILED' ? 'error' : 'warning'"
          :closable="false"
          show-icon
          :title="pendingStatusMessage"
        />
        <el-descriptions :column="1" border size="small" class="pending-desc-list">
          <el-descriptions-item label="当前状态">
            <el-tag
              size="small"
              :type="BOOKING_STATUS_META[pendingBookingResult.bookingStatus]?.type ?? 'warning'"
            >
              {{ BOOKING_STATUS_META[pendingBookingResult.bookingStatus]?.label ?? pendingBookingResult.bookingStatus }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="场馆 / 场地">
            {{ pendingBookingResult.venueNameSnapshot }} · {{ formatCourtDisplayName(pendingBookingResult.sportTypeSnapshot, pendingBookingResult.courtCodeSnapshot) }}
          </el-descriptions-item>
          <el-descriptions-item label="预约日期与时段">
            <span>{{ pendingBookingResult.businessDate }}</span>
            <span v-if="pendingBookingResult.slots.length > 0" class="mono-text">
              （{{
                formatUtcSlotInVenueZone(
                  pendingBookingResult.slots[0]!.slotStartAtUtc,
                  pendingBookingResult.slots[pendingBookingResult.slots.length - 1]!.slotEndAtUtc,
                  pendingBookingResult.venueZoneId,
                )
              }}）
            </span>
          </el-descriptions-item>
          <el-descriptions-item label="费用合计">
            <span class="mono-text">{{ formatConsumerPrice(pendingBookingResult.quotedTotalAmount) }}</span>
          </el-descriptions-item>
        </el-descriptions>
      </div>
      <template #footer>
        <div class="pending-dialog-footer">
          <el-button @click="goToMyBookings">前往我的预约</el-button>
          <el-button
            v-if="pendingBookingResult && pendingBookingResult.bookingStatus !== 'CREATE_FAILED'"
            type="primary"
            :loading="pendingPolling"
            @click="pollPendingOnce(true)"
          >
            立即刷新
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.venue-booking-detail-page {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.top-nav-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.back-btn {
  padding: 0;
  font-size: 13px;
}

.venue-hero-card {
  padding: 24px;
}

.hero-top {
  display: grid;
  grid-template-columns: 320px 1fr;
  gap: 24px;
  align-items: center;
}

.hero-cover-box {
  aspect-ratio: 16 / 10;
  border-radius: var(--svp-radius-lg);
  overflow: hidden;
  background: var(--svp-ink);
}

.hero-cover-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.hero-main {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-width: 0;
}

.hero-title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}

.venue-title {
  margin: 0;
  font-size: 24px;
  font-weight: 700;
  color: var(--svp-ink);
}

.hero-meta-row {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  font-size: 13px;
  color: var(--svp-text-secondary);
}

.meta-item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.venue-desc {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--svp-text-muted);
}

.hero-sport-bar {
  padding-top: 16px;
  border-top: 1px solid var(--svp-border);
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}

.sport-bar-label {
  font-size: 13px;
  font-weight: 500;
  color: var(--svp-text-secondary);
}

.sport-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.sport-pill {
  border: 1px solid var(--svp-border);
  background: var(--svp-bg-page);
  color: var(--svp-text-secondary);
  border-radius: var(--svp-radius-md);
  height: 32px;
  padding: 0 12px;
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  transition:
    background-color var(--svp-duration-fast) var(--svp-ease),
    border-color var(--svp-duration-fast) var(--svp-ease),
    color var(--svp-duration-fast) var(--svp-ease);
}

.sport-pill:hover {
  border-color: var(--svp-border-strong);
  color: var(--svp-ink);
}

.sport-pill.is-active {
  background: var(--svp-primary);
  border-color: var(--svp-primary);
  color: var(--svp-text-inverse);
  font-weight: 600;
}

.pill-count {
  font-size: 12px;
  opacity: 0.84;
}

.booking-workspace-card {
  padding: 24px;
  display: flex;
  flex-direction: column;
  gap: 24px;
}

.workspace-block {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.workspace-divider {
  height: 1px;
  background: var(--svp-border);
}

.block-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
}

.block-title {
  margin: 0;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 16px;
  font-weight: 600;
  color: var(--svp-ink);
}

.step-num {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 2px 8px;
  border-radius: var(--svp-radius-xs);
  border: 1px solid var(--svp-border-strong);
  background: var(--svp-bg-subtle);
  color: var(--svp-primary);
  font-size: 12px;
  font-weight: 600;
}

.block-subtitle {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--svp-text-muted);
}

.slot-title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.date-strip {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 12px;
}

.date-card {
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-card);
  padding: 12px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  cursor: pointer;
  font-family: inherit;
  text-align: left;
  transition:
    background-color var(--svp-duration-fast) var(--svp-ease),
    border-color var(--svp-duration-fast) var(--svp-ease),
    box-shadow var(--svp-duration-fast) var(--svp-ease);
}

.date-card:hover {
  border-color: var(--svp-border-strong);
}

.date-card.is-closed {
  background: var(--svp-bg-page);
}

.date-card.is-active {
  border-color: var(--svp-primary);
  background: var(--svp-primary-soft);
  box-shadow: inset 0 0 0 1px var(--svp-primary);
}

.date-card-top {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
}

.date-relative {
  font-size: 13px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.date-card.is-active .date-relative {
  color: var(--svp-primary);
}

.special-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--svp-warning);
}

.date-short {
  font-size: 12px;
  color: var(--svp-text-secondary);
}

.date-hours {
  font-size: 12px;
  color: var(--svp-text-muted);
  white-space: nowrap;
}

.date-hours.is-closed {
  color: var(--svp-danger);
}

.far-date-banner {
  padding: 12px 16px;
  border-radius: var(--svp-radius-md);
  background: var(--svp-primary-soft);
  border: 1px solid var(--svp-primary-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 13px;
  color: var(--svp-text-secondary);
}

.special-date-note {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--svp-text-secondary);
}

.court-selector-wrap {
  min-height: 76px;
}

.court-selector-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(196px, 1fr));
  gap: 12px;
}

.court-select-card {
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-card);
  padding: 12px 16px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  cursor: pointer;
  font-family: inherit;
  text-align: left;
  transition:
    background-color var(--svp-duration-fast) var(--svp-ease),
    border-color var(--svp-duration-fast) var(--svp-ease),
    box-shadow var(--svp-duration-fast) var(--svp-ease);
}

.court-select-card:hover {
  border-color: var(--svp-border-strong);
}

.court-select-card.is-active {
  border-color: var(--svp-primary);
  background: var(--svp-primary-soft);
  box-shadow: inset 0 0 0 1px var(--svp-primary);
}

.court-select-top {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.court-select-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.court-select-card.is-active .court-select-name {
  color: var(--svp-primary);
}

.court-avail-tag {
  font-size: 12px;
  padding: 2px 8px;
  border-radius: var(--svp-radius-xs);
  background: var(--svp-primary-soft);
  color: var(--svp-primary);
  font-weight: 500;
}

.court-avail-tag.is-zero {
  background: var(--svp-bg-subtle);
  color: var(--svp-text-muted);
}

.court-daily-price {
  font-size: 13px;
  font-weight: 600;
  color: var(--svp-primary);
}

.court-daily-price.is-muted {
  font-weight: 400;
  color: var(--svp-text-muted);
}

.slot-legend {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 16px;
  font-size: 12px;
  color: var(--svp-text-secondary);
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.legend-dot {
  width: 10px;
  height: 10px;
  border-radius: 3px;
}

.legend-dot.is-available {
  background: var(--svp-bg-card);
  border: 1.5px solid var(--svp-primary);
}

.legend-dot.is-selected {
  background: var(--svp-primary);
}

.legend-dot.is-booked {
  background: var(--svp-bg-elevated);
  border: 1px solid var(--svp-border-strong);
}

.legend-dot.is-unavailable {
  background: var(--svp-bg-page);
  border: 1px dashed var(--svp-border-strong);
}

.slots-area-wrap {
  min-height: 112px;
}

.slots-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(160px, 1fr));
  gap: 12px;
}

.slot-card {
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-card);
  padding: 12px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 6px;
  font-family: inherit;
  text-align: left;
  transition:
    background-color var(--svp-duration-fast) var(--svp-ease),
    border-color var(--svp-duration-fast) var(--svp-ease),
    color var(--svp-duration-fast) var(--svp-ease);
}

/* 可预约：纯白底 + 清晰边框，克制耐看 */
.slot-card.is-available {
  border-color: var(--svp-border-strong);
  background: var(--svp-bg-card);
  cursor: pointer;
}

.slot-card.is-available:hover {
  border-color: var(--svp-primary);
  background: var(--svp-primary-soft);
}

/* 已选中：球场松绿实底 + 纯白高对比文字 */
.slot-card.is-selected {
  border-color: var(--svp-primary);
  background: var(--svp-primary);
  color: var(--svp-text-inverse);
}

.slot-card.is-selected:hover {
  border-color: var(--svp-primary-hover);
  background: var(--svp-primary-hover);
}

/* 已约满：沉稳中性浅灰，告别满屏粉红噪点 */
.slot-card.is-booked {
  border-color: var(--svp-border);
  background: var(--svp-bg-subtle);
  cursor: not-allowed;
}

/* 不可预约：极淡虚线灰底 */
.slot-card.is-unavailable {
  border-style: dashed;
  border-color: var(--svp-border);
  background: var(--svp-bg-page);
  opacity: 0.72;
  cursor: not-allowed;
}

.slot-time {
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.slot-card.is-booked .slot-time,
.slot-card.is-unavailable .slot-time {
  color: var(--svp-text-muted);
}

.slot-card.is-selected .slot-time {
  color: var(--svp-text-inverse);
}

.slot-price {
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-primary);
}

.slot-card.is-booked .slot-price {
  color: var(--svp-text-muted);
}

.slot-card.is-selected .slot-price {
  color: var(--svp-text-inverse);
}

.slot-price.is-empty {
  font-size: 12px;
  font-weight: 500;
  color: var(--svp-text-muted);
}

.slot-status-row {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 2px;
}

.slot-status-badge {
  font-size: 12px;
  font-weight: 500;
  padding: 2px 8px;
  border-radius: var(--svp-radius-xs);
}

.slot-card.is-available .slot-status-badge {
  background: var(--svp-primary-soft);
  color: var(--svp-primary);
}

.slot-card.is-selected .slot-status-badge {
  background: rgba(255, 255, 255, 0.2);
  color: var(--svp-text-inverse);
}

.slot-card.is-booked .slot-status-badge {
  background: var(--svp-bg-elevated);
  color: var(--svp-text-secondary);
}

.slot-card.is-unavailable .slot-status-badge {
  background: var(--svp-bg-subtle);
  color: var(--svp-text-muted);
}

.slot-reason {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.booking-footer-bar {
  margin-top: 8px;
  padding: 16px 24px;
  border-radius: var(--svp-radius-lg);
  background: var(--svp-ink);
  color: var(--svp-text-inverse);
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 16px;
  box-shadow: var(--svp-shadow-md);
}

.booking-summary-left {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.selected-summary-main {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.summary-title-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 13px;
  color: var(--svp-text-inverse);
}

.range-highlight {
  color: #6ee7b7;
}

.summary-total-line {
  font-size: 13px;
  color: rgba(244, 246, 245, 0.78);
}

.total-amount {
  font-size: 20px;
  font-weight: 700;
  color: #6ee7b7;
}

.booking-empty-summary {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: rgba(244, 246, 245, 0.72);
}

.info-collapse-card {
  padding: 8px 24px;
}

.info-collapse-card :deep(.el-collapse) {
  border-top: none;
  border-bottom: none;
}

.info-collapse-card :deep(.el-collapse-item__header),
.info-collapse-card :deep(.el-collapse-item__wrap) {
  border-bottom: none;
}

.collapse-title-bar {
  width: 100%;
  padding-right: 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
}

.collapse-title-left {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--svp-text-primary);
}

.collapse-heading {
  font-size: 14px;
  font-weight: 600;
}

.collapse-summary-tags {
  display: flex;
  align-items: center;
  gap: 8px;
}

.collapse-body {
  padding: 8px 0 16px;
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.hours-section {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.sub-info-title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--svp-text-secondary);
}

.weekly-hours-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(196px, 1fr));
  gap: 12px;
}

.weekly-hour-item {
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-card);
  padding: 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 13px;
}

.weekly-hour-item.is-closed {
  background: var(--svp-bg-subtle);
}

.weekly-day-label {
  font-weight: 500;
  color: var(--svp-text-primary);
}

.weekly-time-range {
  color: var(--svp-text-secondary);
  font-size: 12px;
}

.weekly-slots-count {
  color: var(--svp-text-muted);
  font-size: 12px;
}

.weekly-closed-text,
.muted-text {
  color: var(--svp-text-muted);
  font-size: 12px;
}

.special-date-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

@media (max-width: 960px) {
  .hero-top {
    grid-template-columns: 1fr;
  }

  .date-strip {
    grid-template-columns: repeat(auto-fill, minmax(120px, 1fr));
  }
}

.pending-dialog-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.pending-dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}
</style>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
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
import { venueApi } from '@/api/venue';
import { isApiRequestError } from '@/types/api';
import { formatCourtDisplayName, type CourtSummary } from '@/types/court';
import type { PublicVenueDetail } from '@/types/discovery';
import { formatBusinessDateWeekday } from '@/types/pricing';
import {
  WEEKDAY_LABEL_MAP,
  calculateHourlySlots,
  type ScheduleRuleItem,
  type SpecialDateRuleItem,
} from '@/types/schedule';
import { SPORT_TYPE_LABEL_MAP, type SportType, type VenueStatus } from '@/types/venue';
import {
  addDaysToDateStr,
  buildCourtTimeSlots,
  buildUpcomingDateOptions,
  formatConsumerPrice,
  formatLocalCalendarDateStr,
  getIsoWeekdayFromDateStr,
  getVenueNowParts,
  resolveDateSchedule,
  summarizeCourtDailyPrice,
  type CourtDailyPriceSummary,
} from '@/utils/venueBookingView';

interface SportSelectorItem {
  sportType: SportType;
  label: string;
  courtCount: number;
}

interface CourtSelectionCardItem {
  court: CourtSummary;
  displayName: string;
  dailyPrice: CourtDailyPriceSummary;
}

const route = useRoute();
const router = useRouter();

const venueId = computed(() => String(route.params.venueId || ''));

const loading = ref(false);
const detail = ref<PublicVenueDetail | null>(null);

const selectedSportType = ref<SportType | null>(null);
const selectedDate = ref<string>('');
const selectedCourtId = ref<string | null>(null);
const expandedInfoNames = ref<string[]>([]);

const venueStatusMeta: Partial<
  Record<VenueStatus, { label: string; type: 'success' | 'warning' | 'info' }>
> = {
  OPEN: { label: '营业中', type: 'success' },
  PAUSED: { label: '暂停营业', type: 'warning' },
};

const venue = computed(() => detail.value?.venue ?? null);
const courts = computed(() => detail.value?.courts ?? []);
const schedules = computed(() => detail.value?.schedules ?? []);
const specialDates = computed(() => detail.value?.specialDates ?? []);
const priceRules = computed(() => detail.value?.priceRules ?? []);

const isPaused = computed(() => venue.value?.venueStatus === 'PAUSED');

const venueNow = computed(() => getVenueNowParts(venue.value?.zoneId || 'Asia/Shanghai'));
const venueToday = computed(() => venueNow.value.dateStr);
const maxBookableDate = computed(() => addDaysToDateStr(venueToday.value, 29));

const sportSelectorItems = computed<SportSelectorItem[]>(() =>
  (venue.value?.sportTypes ?? []).map((sportType) => ({
    sportType,
    label: SPORT_TYPE_LABEL_MAP[sportType] ?? sportType,
    courtCount: courts.value.filter((court) => court.sportType === sportType).length,
  })),
);

const selectedSportLabel = computed(() =>
  selectedSportType.value ? (SPORT_TYPE_LABEL_MAP[selectedSportType.value] ?? selectedSportType.value) : '',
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

const selectedDateSchedule = computed(() =>
  selectedDate.value
    ? resolveDateSchedule(selectedDate.value, schedules.value, specialDates.value)
    : {
        isOpen: false,
        openTime: null,
        closeTime: null,
        isSpecialDate: false,
        remark: '',
        closedReason: '',
      },
);

const courtsForSelectedSport = computed(() => {
  if (!selectedSportType.value) {
    return [];
  }
  return courts.value.filter((court) => court.sportType === selectedSportType.value);
});

const courtCardItems = computed<CourtSelectionCardItem[]>(() =>
  courtsForSelectedSport.value.map((court) => ({
    court,
    displayName: formatCourtDisplayName(court.sportType, court.courtCode),
    dailyPrice: summarizeCourtDailyPrice(
      court,
      selectedDate.value || venueToday.value,
      schedules.value,
      specialDates.value,
      priceRules.value,
    ),
  })),
);

const selectedCourt = computed<CourtSummary | null>(() => {
  if (!selectedCourtId.value) {
    return null;
  }
  return courtsForSelectedSport.value.find((c) => c.courtId === selectedCourtId.value) ?? null;
});

const selectedCourtDisplayName = computed(() =>
  selectedCourt.value
    ? formatCourtDisplayName(selectedCourt.value.sportType, selectedCourt.value.courtCode)
    : '',
);

const slotBuildResult = computed(() => {
  if (!selectedCourt.value || !venue.value || !selectedDate.value) {
    return {
      schedule: selectedDateSchedule.value,
      slots: [],
    };
  }
  return buildCourtTimeSlots({
    court: selectedCourt.value,
    dateStr: selectedDate.value,
    venueStatus: venue.value.venueStatus,
    venueNow: venueNow.value,
    schedules: schedules.value,
    specialDates: specialDates.value,
    priceRules: priceRules.value,
  });
});

const timeSlots = computed(() => slotBuildResult.value.slots);

const sortedSchedules = computed<ScheduleRuleItem[]>(() =>
  [...schedules.value].sort((a, b) => a.weekday - b.weekday),
);

const openWeekdaysCount = computed(() => sortedSchedules.value.filter((s) => s.isOpen).length);

const bookingActionButtonText = computed(() => {
  if (isPaused.value) {
    return '场馆暂停营业，暂不可预约';
  }
  if (!selectedDateSchedule.value.isOpen) {
    return '当日暂不营业';
  }
  if (!selectedCourt.value) {
    return '请选择可用场地';
  }
  return '预约模块接入后开放下单';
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

function syncDefaultSelections(): void {
  const sports = venue.value?.sportTypes ?? [];
  if (!selectedSportType.value || !sports.includes(selectedSportType.value)) {
    const preferred =
      sports.find((sport) => courts.value.some((court) => court.sportType === sport)) ??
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

  const matchingCourts = courtsForSelectedSport.value;
  if (
    !selectedCourtId.value ||
    !matchingCourts.some((court) => court.courtId === selectedCourtId.value)
  ) {
    selectedCourtId.value = matchingCourts[0]?.courtId ?? null;
  }
}

function selectSport(sportType: SportType): void {
  if (selectedSportType.value === sportType) {
    return;
  }
  selectedSportType.value = sportType;
  const firstCourt = courts.value.find((court) => court.sportType === sportType);
  selectedCourtId.value = firstCourt?.courtId ?? null;
}

function selectDate(dateStr: string): void {
  if (dateStr < venueToday.value || dateStr > maxBookableDate.value) {
    return;
  }
  selectedDate.value = dateStr;
}

function selectCourt(courtId: string): void {
  selectedCourtId.value = courtId;
}

async function fetchDetail(): Promise<void> {
  if (!venueId.value) {
    return;
  }
  loading.value = true;
  try {
    detail.value = await venueApi.getPublicVenueDetail(venueId.value);
    syncDefaultSelections();
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '场馆不存在或暂未上架');
    await router.replace({ name: 'venues' });
  } finally {
    loading.value = false;
  }
}

watch(
  () => venueId.value,
  () => {
    selectedSportType.value = null;
    selectedDate.value = '';
    selectedCourtId.value = null;
    expandedInfoNames.value = [];
    void fetchDetail();
  },
);

onMounted(() => {
  void fetchDetail();
});
</script>

<template>
  <div class="venue-booking-detail-page">
    <div class="top-nav-bar">
      <el-button link :icon="ArrowLeft" class="back-btn" @click="goBack">
        返回场馆发现
      </el-button>
      <el-button :loading="loading" :icon="Refresh" @click="fetchDetail">刷新</el-button>
    </div>

    <!-- 1. 场馆头部信息 + 运动项目选择 -->
    <section v-loading="loading" class="svp-card venue-hero-card">
      <template v-if="venue">
        <div class="hero-top">
          <div class="hero-main">
            <div class="hero-title-row">
              <h1 class="venue-title">{{ venue.venueName }}</h1>
              <el-tag
                size="small"
                :type="venueStatusMeta[venue.venueStatus]?.type ?? 'info'"
                effect="light"
              >
                {{ venueStatusMeta[venue.venueStatus]?.label ?? venue.venueStatus }}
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
          </div>
        </div>

        <div class="hero-sport-bar">
          <span class="sport-bar-label">选择运动项目</span>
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
      </template>
    </section>

    <!-- 暂停营业提示 -->
    <el-alert
      v-if="venue && isPaused"
      type="warning"
      show-icon
      :closable="false"
      title="该场馆当前处于「暂停营业」状态，仅支持查看场地与价格信息，暂不可发起预约。"
    />

    <!-- 2. 主预约工作区：选择日期 -> 选择场地 -> 查看当天时间片与价格 -->
    <section v-if="detail && selectedSportType" class="svp-card booking-workspace-card">
      <!-- Step 1: 日期栏（未来7天 + 30天日历入口） -->
      <div class="workspace-block">
        <div class="block-header">
          <div>
            <h2 class="block-title">选择预约日期</h2>
            <p class="block-subtitle">
              支持提前浏览未来 30 天安排（当前显示近 7 天，右侧日历可选第 8~30 天）
            </p>
          </div>

          <div class="calendar-picker-wrap">
            <el-date-picker
              v-model="selectedDate"
              type="date"
              value-format="YYYY-MM-DD"
              :clearable="false"
              :editable="false"
              :disabled-date="disableBeyondThirtyDays"
              placeholder="选择未来 30 天日期"
              style="width: 190px"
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

      <!-- Step 2: 按运动类型展示启用中的场地 -->
      <div class="workspace-block">
        <div class="block-header">
          <div>
            <h2 class="block-title">选择{{ selectedSportLabel }}场地</h2>
            <p class="block-subtitle">
              共 {{ courtCardItems.length }} 块启用中场地，卡片内展示所选日期的每小时有效价格
            </p>
          </div>
        </div>

        <el-empty
          v-if="courtCardItems.length === 0"
          :image-size="64"
          :description="`该场馆暂无可用的${selectedSportLabel}场地`"
        />

        <div v-else class="court-selector-grid">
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
              <span class="court-code-tag mono-text">{{ item.court.courtCode }}</span>
            </div>
            <div
              class="court-daily-price mono-text"
              :class="{ 'is-muted': item.dailyPrice.minPrice === null }"
            >
              {{ item.dailyPrice.label }}
            </div>
          </button>
        </div>
      </div>

      <div class="workspace-divider" />

      <!-- Step 3: 选中场地当天时间片、价格与状态 -->
      <div class="workspace-block">
        <div class="block-header">
          <div>
            <div class="slot-title-row">
              <h2 class="block-title">
                {{
                  selectedCourtDisplayName
                    ? `${selectedCourtDisplayName} · 当天时间片与价格`
                    : '当天时间片与价格'
                }}
              </h2>
              <el-tag v-if="selectedDate" size="small" effect="plain" class="mono-text">
                {{ selectedDate }} {{ selectedDateWeekdayLabel }}
              </el-tag>
            </div>
            <p class="block-subtitle">
              按 60 分钟整点切分，展示最终生效价格；暂停营业、已过时段或未定价时段均不可预约
            </p>
          </div>

          <div class="slot-legend" aria-label="时间片状态图例">
            <span class="legend-item">
              <span class="legend-dot is-available" />
              <span>可预约</span>
            </span>
            <span class="legend-item">
              <span class="legend-dot is-booked" />
              <span>已约满</span>
            </span>
            <span class="legend-item">
              <span class="legend-dot is-unavailable" />
              <span>不可预约</span>
            </span>
            <span class="legend-item">
              <span class="legend-dot is-pending-sync" />
              <span>待接入预约</span>
            </span>
          </div>
        </div>

        <el-alert
          v-if="!isPaused && selectedCourt && selectedDateSchedule.isOpen"
          type="info"
          show-icon
          :closable="false"
          title="时间片与单价已对接真实场馆数据；实时余量占用（可预约 / 已约满）及选片下单将在预约模块接入后同步生效。"
        />

        <el-empty
          v-if="!selectedCourt"
          :image-size="64"
          description="请先在上方选择一块可用场地"
        />

        <el-empty
          v-else-if="!selectedDateSchedule.isOpen"
          :image-size="64"
          :description="`${selectedDate}（${selectedDateWeekdayLabel}）${selectedDateSchedule.closedReason}，暂无可展示时间片`"
        />

        <div v-else class="slots-grid">
          <div
            v-for="slot in timeSlots"
            :key="slot.startTime"
            class="slot-card"
            :class="{
              'is-available': slot.status === 'AVAILABLE',
              'is-booked': slot.status === 'BOOKED',
              'is-unavailable': slot.status === 'UNAVAILABLE',
              'is-pending-sync': slot.status === 'PENDING_SYNC',
            }"
          >
            <div class="slot-time mono-text">{{ slot.startTime }} - {{ slot.endTime }}</div>
            <div class="slot-price mono-text" :class="{ 'is-empty': slot.price === null }">
              {{ slot.price !== null ? formatConsumerPrice(slot.price) : '暂未定价' }}
            </div>
            <div class="slot-status-row">
              <span class="slot-status-badge">{{ slot.statusLabel }}</span>
              <span
                v-if="slot.status === 'UNAVAILABLE'"
                class="slot-reason"
              >
                {{ slot.statusReason }}
              </span>
            </div>
          </div>
        </div>

        <!-- 底部预约栏 -->
        <div class="booking-footer-bar">
          <div class="booking-selection-summary">
            <el-icon><Calendar /></el-icon>
            <span v-if="selectedCourt">
              当前查看：<strong>{{ selectedCourtDisplayName }}</strong> ·
              <span class="mono-text">{{ selectedDate }}</span>
              （{{ selectedDateWeekdayLabel }}）
            </span>
            <span v-else>暂未选择具体场地</span>
          </div>

          <el-button type="primary" size="large" disabled>
            {{ bookingActionButtonText }}
          </el-button>
        </div>
      </div>
    </section>

    <!-- 3. 常规营业时间与特殊日期安排（可展开信息区，默认折叠） -->
    <section v-if="detail" class="svp-card info-collapse-card">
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
              <h3 class="sub-info-title">常规每周营业时间（时区：{{ venue?.zoneId }}）</h3>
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
  </div>
</template>

<style scoped>
.venue-booking-detail-page {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.top-nav-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.back-btn {
  padding: 0;
  font-size: 13.5px;
}

.venue-hero-card {
  padding: 22px 24px;
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.hero-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
}

.hero-main {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.hero-title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.venue-title {
  margin: 0;
  font-size: 21px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.hero-meta-row {
  display: flex;
  flex-wrap: wrap;
  gap: 18px;
  font-size: 13px;
  color: var(--svp-text-secondary);
}

.meta-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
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
  background: var(--svp-bg-subtle);
  color: var(--svp-text-secondary);
  border-radius: 999px;
  padding: 6px 14px;
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  transition: all 0.15s ease;
}

.sport-pill:hover {
  border-color: var(--svp-primary);
  color: var(--svp-primary);
}

.sport-pill.is-active {
  background: var(--svp-primary);
  border-color: var(--svp-primary);
  color: #ffffff;
  font-weight: 500;
}

.pill-count {
  font-size: 11.5px;
  opacity: 0.85;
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
  gap: 14px;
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
  font-size: 16px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.block-subtitle {
  margin: 4px 0 0;
  font-size: 12.5px;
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
  gap: 10px;
}

.date-card {
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-card);
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  cursor: pointer;
  font-family: inherit;
  text-align: left;
  transition: all 0.15s ease;
}

.date-card:hover {
  border-color: var(--svp-primary);
}

.date-card.is-closed {
  background: var(--svp-bg-subtle);
}

.date-card.is-active {
  border-color: var(--svp-primary);
  background: var(--svp-primary-soft);
  box-shadow: 0 0 0 1px var(--svp-primary-border);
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
  font-size: 12.5px;
  color: var(--svp-text-secondary);
}

.date-hours {
  font-size: 11.5px;
  color: var(--svp-text-muted);
  white-space: nowrap;
}

.date-hours.is-closed {
  color: var(--svp-danger);
}

.far-date-banner {
  padding: 10px 14px;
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
  font-size: 12.5px;
  color: var(--svp-text-secondary);
}

.court-selector-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(185px, 1fr));
  gap: 12px;
}

.court-select-card {
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-card);
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  cursor: pointer;
  font-family: inherit;
  text-align: left;
  transition: all 0.15s ease;
}

.court-select-card:hover {
  border-color: var(--svp-primary);
}

.court-select-card.is-active {
  border-color: var(--svp-primary);
  background: var(--svp-primary-soft);
  box-shadow: 0 0 0 1px var(--svp-primary-border);
}

.court-select-top {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.court-select-name {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.court-select-card.is-active .court-select-name {
  color: var(--svp-primary);
}

.court-code-tag {
  font-size: 11.5px;
  padding: 1px 6px;
  border-radius: var(--svp-radius-sm);
  background: var(--svp-bg-subtle);
  color: var(--svp-text-muted);
  border: 1px solid var(--svp-border);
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
  gap: 14px;
  font-size: 12px;
  color: var(--svp-text-secondary);
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.legend-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.legend-dot.is-available {
  background: var(--svp-success);
}

.legend-dot.is-booked {
  background: var(--svp-danger);
}

.legend-dot.is-unavailable {
  background: #94a3b8;
}

.legend-dot.is-pending-sync {
  background: var(--svp-primary);
}

.slots-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(156px, 1fr));
  gap: 12px;
}

.slot-card {
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-card);
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.slot-card.is-available {
  border-color: #bbf7d0;
  background: var(--svp-success-bg);
}

.slot-card.is-booked {
  border-color: #fecaca;
  background: var(--svp-danger-bg);
}

.slot-card.is-unavailable {
  border-color: var(--svp-border);
  background: var(--svp-bg-subtle);
  opacity: 0.78;
}

.slot-card.is-pending-sync {
  border-color: var(--svp-primary-border);
  background: #ffffff;
}

.slot-time {
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.slot-price {
  font-size: 15px;
  font-weight: 600;
  color: var(--svp-primary);
}

.slot-price.is-empty {
  font-size: 12.5px;
  font-weight: 500;
  color: var(--svp-text-muted);
}

.slot-status-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  margin-top: 2px;
}

.slot-status-badge {
  font-size: 11.5px;
  font-weight: 500;
  padding: 1px 7px;
  border-radius: var(--svp-radius-sm);
}

.slot-card.is-available .slot-status-badge {
  background: #dcfce7;
  color: var(--svp-success);
}

.slot-card.is-booked .slot-status-badge {
  background: #fee2e2;
  color: var(--svp-danger);
}

.slot-card.is-unavailable .slot-status-badge {
  background: #e2e8f0;
  color: var(--svp-text-muted);
}

.slot-card.is-pending-sync .slot-status-badge {
  background: var(--svp-primary-soft);
  color: var(--svp-primary);
}

.slot-reason {
  font-size: 11px;
  color: var(--svp-text-muted);
}

.booking-footer-bar {
  margin-top: 6px;
  padding-top: 16px;
  border-top: 1px solid var(--svp-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
}

.booking-selection-summary {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13.5px;
  color: var(--svp-text-secondary);
}

.info-collapse-card {
  padding: 6px 24px;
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
  gap: 10px;
}

.collapse-title-left {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--svp-text-primary);
}

.collapse-heading {
  font-size: 15px;
  font-weight: 600;
}

.collapse-summary-tags {
  display: flex;
  align-items: center;
  gap: 8px;
}

.collapse-body {
  padding: 8px 0 14px;
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.hours-section {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.sub-info-title {
  margin: 0;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--svp-text-secondary);
}

.weekly-hours-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(195px, 1fr));
  gap: 10px;
}

.weekly-hour-item {
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-card);
  padding: 10px 12px;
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
  font-size: 12.5px;
}

.weekly-slots-count {
  color: var(--svp-text-muted);
  font-size: 11.5px;
}

.weekly-closed-text,
.muted-text {
  color: var(--svp-text-muted);
  font-size: 12.5px;
}

.special-date-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

@media (max-width: 960px) {
  .date-strip {
    grid-template-columns: repeat(auto-fill, minmax(120px, 1fr));
  }
}
</style>

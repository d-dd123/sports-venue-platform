<script setup lang="ts">
import { computed, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  ArrowLeft,
  ChevronDown,
  Clock,
  MapPin,
  Phone,
  RefreshCw,
  ShieldCheck,
} from 'lucide-vue-next';
import {
  AppButton,
  AppDatePicker,
  AppErrorState,
  AppInlineAlert,
  AppModal,
  AppSkeleton,
  StatusBadge,
} from '@/components/ui';
import BookingSlotMatrix from '@/components/v2/BookingSlotMatrix.vue';
import VenueMediaFrame from '@/components/v2/VenueMediaFrame.vue';
import { useVenueBookingDetail } from '@/composables/useVenueBookingDetail';
import { BOOKING_STATUS_SPEC, VENUE_STATUS_SPEC } from '@/domain/statusRegistry';
import { formatUtcSlotInVenueZone } from '@/types/booking';
import { formatBusinessDateWeekday } from '@/types/pricing';
import { calculateHourlySlots, WEEKDAY_LABEL_MAP } from '@/types/schedule';
import { formatConsumerPrice } from '@/utils/venueBookingView';

const route = useRoute();
const router = useRouter();
const venueId = computed(() => String(route.params.venueId || ''));

const {
  loadingDetail,
  detailError,
  loadingAvailability,
  availabilityError,
  venue,
  specialDates,
  sortedSchedules,
  effectiveVenueStatus,
  isPaused,
  venueToday,
  maxViewableDate,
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
} = useVenueBookingDetail(venueId);

const scheduleDisclosureOpen = ref(false);
const confirmModalOpen = ref(false);

const venueStatusBadge = computed(() => {
  const status = effectiveVenueStatus.value;
  if (!status) return null;
  return VENUE_STATUS_SPEC[status] ?? null;
});

const pendingStatusBadge = computed(() => {
  const status = pendingBookingResult.value?.bookingStatus;
  if (!status) return null;
  return BOOKING_STATUS_SPEC[status] ?? null;
});

function handleDatePickerChange(value: string | [string, string]): void {
  if (typeof value === 'string' && value) {
    selectDate(value);
  }
}

function handleOpenConfirm(): void {
  if (!canSubmitBooking.value) return;
  confirmModalOpen.value = true;
}

async function handleConfirmSubmit(): Promise<void> {
  confirmModalOpen.value = false;
  await submitBooking();
}

function goBackToVenues(): void {
  void router.push({ name: 'venues' });
}

function goToMyBookings(): void {
  stopPendingPolling();
  pendingModalOpen.value = false;
  void router.push({ name: 'bookings' });
}

function goToMyOrders(): void {
  void router.push({ name: 'orders' });
}
</script>

<template>
  <div class="space-y-8 pb-8">
    <!-- Top Breadcrumb & Refresh Bar -->
    <div class="flex items-center justify-between gap-4">
      <button
        type="button"
        class="inline-flex items-center gap-1.5 rounded-control text-[13px] font-medium text-ink-secondary hover:text-ink transition-colors"
        @click="goBackToVenues"
      >
        <ArrowLeft class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
        <span>返回找场馆</span>
      </button>

      <AppButton
        size="sm"
        variant="ghost"
        :loading="loadingAvailability"
        :disabled="loadingDetail || !venue"
        @click="fetchAvailability"
      >
        <template #icon><RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" /></template>
        刷新实时场次
      </AppButton>
    </div>

    <!-- Detail Loading Skeleton -->
    <div v-if="loadingDetail" class="space-y-8">
      <div class="grid grid-cols-12 gap-8">
        <div class="col-span-7">
          <AppSkeleton height="360px" rounded="lg" />
        </div>
        <div class="col-span-5 space-y-4 py-2">
          <AppSkeleton width="70%" height="32px" />
          <AppSkeleton width="90%" height="18px" />
          <AppSkeleton width="55%" height="18px" />
          <AppSkeleton width="100%" height="72px" />
          <div class="flex gap-2 pt-2">
            <AppSkeleton width="96px" height="36px" />
            <AppSkeleton width="96px" height="36px" />
          </div>
        </div>
      </div>
      <AppSkeleton height="280px" rounded="lg" />
    </div>

    <!-- Detail Error + Retry State (Never kicks user away automatically) -->
    <AppErrorState
      v-else-if="detailError"
      variant="page"
      title="无法加载场馆详情"
      :description="detailError"
      retry-text="重新加载"
      @retry="fetchPageData"
    >
      <template #actions>
        <AppButton size="sm" variant="ghost" @click="goBackToVenues">返回列表</AppButton>
      </template>
    </AppErrorState>

    <!-- Main Loaded Venue Experience -->
    <template v-else-if="venue">
      <!-- Editorial Venue Overview (12-col: 7 Photography / 5 Info & Sport Switcher) -->
      <section class="grid grid-cols-12 gap-8 items-start">
        <div class="col-span-7">
          <VenueMediaFrame
            :cover-url="venue.coverUrl"
            :venue-id="venue.venueId"
            :sport-type="selectedSportType ?? venue.sportTypes[0] ?? null"
            :alt="venue.venueName"
            aspect="16/9"
          >
            <template v-if="venueStatusBadge" #badge>
              <StatusBadge
                :label="venueStatusBadge.label"
                :tone="venueStatusBadge.tone"
                :show-dot="venueStatusBadge.showDot"
              />
            </template>
          </VenueMediaFrame>
        </div>

        <div class="col-span-5 flex flex-col gap-5">
          <div class="space-y-2.5">
            <div class="flex flex-wrap items-center gap-2">
              <h1 class="text-[28px] font-semibold tracking-tight text-ink leading-tight">
                {{ venue.venueName }}
              </h1>
            </div>

            <div class="space-y-1.5 text-[14px] text-ink-secondary">
              <div class="flex items-start gap-2">
                <MapPin class="h-4 w-4 shrink-0 text-ink-muted mt-1" :stroke-width="1.5" aria-hidden="true" />
                <span class="leading-relaxed">
                  {{ locationText }}<span v-if="locationText && venue.address"> · </span>{{ venue.address }}
                </span>
              </div>
              <div class="flex flex-wrap items-center gap-x-5 gap-y-1.5 text-[13px]">
                <span class="inline-flex items-center gap-1.5 num-tabular">
                  <Phone class="h-3.5 w-3.5 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
                  <span>{{ venue.contactPhone }}</span>
                </span>
                <span class="inline-flex items-center gap-1.5 text-ink-muted">
                  <Clock class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
                  <span>营业时区 {{ venue.zoneId }}</span>
                </span>
              </div>
            </div>
          </div>

          <p
            v-if="venue.description"
            class="text-[14px] text-ink-secondary leading-[1.65] max-w-[65ch]"
          >
            {{ venue.description }}
          </p>

          <!-- Compact Real-Time Snapshot Facts (No fake stats) -->
          <div class="grid grid-cols-2 gap-3 rounded-card border border-border-subtle bg-surface-subtle p-3.5">
            <div>
              <div class="text-xs text-ink-muted">{{ selectedDate || '今日' }} 可约时段</div>
              <div class="mt-0.5 text-lg font-semibold text-ink num-tabular">
                <template v-if="loadingAvailability">—</template>
                <template v-else>{{ totalAvailableSlotsToday }} 片</template>
              </div>
            </div>
            <div class="border-l border-border-subtle pl-3">
              <div class="text-xs text-ink-muted">{{ selectedSportLabel || '当前项目' }}参考价</div>
              <div class="mt-0.5 text-lg font-semibold text-ink num-tabular">
                <template v-if="loadingAvailability">—</template>
                <template v-else-if="minAvailablePrice !== null">
                  {{ formatConsumerPrice(minAvailablePrice) }}<span class="text-xs font-normal text-ink-muted"> / 时起</span>
                </template>
                <template v-else>暂无可约报价</template>
              </div>
            </div>
          </div>

          <!-- Sport Type Selector -->
          <div class="space-y-2">
            <div class="text-xs font-medium text-ink-muted">选择运动项目</div>
            <div class="flex flex-wrap gap-2" role="tablist" aria-label="运动项目切换">
              <button
                v-for="item in sportSelectorItems"
                :key="item.sportType"
                type="button"
                role="tab"
                :aria-selected="selectedSportType === item.sportType"
                :class="[
                  'inline-flex h-9 items-center gap-1.5 rounded-control border px-3.5 text-[13px] font-medium transition-colors duration-120',
                  selectedSportType === item.sportType
                    ? 'border-brand bg-brand-soft text-brand font-semibold'
                    : 'border-border-default bg-surface text-ink-secondary hover:bg-surface-hover hover:text-ink',
                ]"
                @click="selectSport(item.sportType)"
              >
                <span>{{ item.label }}</span>
                <span class="text-xs opacity-75 num-tabular">{{ item.courtCount }}块</span>
              </button>
            </div>
          </div>
        </div>
      </section>

      <!-- Paused Venue Banner -->
      <AppInlineAlert
        v-if="isPaused"
        tone="warning"
        title="当前场馆暂停营业"
        description="您仍可查看该场馆的场地排期与参考价格，暂停期间暂不支持提交在线预约。"
      />

      <!-- Core 12-Col Booking Workspace: Left 8 Cols (Date + 2D Matrix) / Right 4 Cols (Sticky Summary Rail) -->
      <section class="grid grid-cols-12 gap-8 items-start">
        <div class="col-span-8 space-y-5 min-w-0">
          <!-- Section Heading + Date Picker -->
          <div class="flex flex-wrap items-end justify-between gap-3">
            <div>
              <h2 class="text-base font-semibold text-ink">
                实时场地与时段选择
              </h2>
              <p class="mt-0.5 text-xs text-ink-muted">
                可查看今起 30 天（未来 29 天内）档期，支持预约未来 7 天（含今日）内连续 1–4 小时整点场次。
              </p>
            </div>

            <div class="w-[164px] shrink-0">
              <AppDatePicker
                :model-value="selectedDate"
                mode="date"
                size="sm"
                :min="venueToday"
                :max="maxViewableDate"
                @change="handleDatePickerChange"
              />
            </div>
          </div>

          <!-- 7-Day Horizontal Quick Date Strip -->
          <div class="grid grid-cols-7 gap-2">
            <button
              v-for="day in sevenDayOptions"
              :key="day.dateStr"
              type="button"
              :aria-pressed="selectedDate === day.dateStr"
              :class="[
                'relative flex flex-col items-start rounded-control border px-2.5 py-2 text-left transition-colors duration-120',
                selectedDate === day.dateStr
                  ? 'border-brand bg-brand-soft text-brand'
                  : 'border-border-subtle bg-surface text-ink hover:border-border-strong hover:bg-surface-subtle',
              ]"
              @click="selectDate(day.dateStr)"
            >
              <div class="flex w-full items-center justify-between gap-1">
                <span class="text-xs font-semibold">{{ day.relativeLabel }}</span>
                <span
                  v-if="day.isSpecialDate"
                  class="h-1.5 w-1.5 rounded-full bg-status-info-dot"
                  title="特殊日期安排"
                />
              </div>
              <span class="mt-0.5 text-[11px] num-tabular opacity-80">{{ day.shortDate }}</span>
              <span
                class="mt-1 text-[10px] num-tabular truncate w-full"
                :class="day.isOpen ? 'text-ink-muted' : 'text-status-danger-text'"
              >
                {{ day.isOpen ? day.hoursText : '休馆' }}
              </span>
            </button>
          </div>

          <!-- Far-date browse-only notice -->
          <AppInlineAlert
            v-if="isBeyondBookingWindow"
            tone="info"
            compact
            :description="`正在浏览远期日期 ${selectedDate}（${selectedDateWeekdayLabel}）。当前仅支持查看档期与参考价，暂未开放下单。`"
          >
            <template #actions>
              <AppButton size="sm" variant="secondary" @click="selectDate(venueToday)">
                回到今天
              </AppButton>
            </template>
          </AppInlineAlert>

          <AppInlineAlert
            v-else-if="!isSelectedDateInSevenDays && selectedDate"
            tone="info"
            compact
            :description="`当前已选日期：${selectedDate}（${selectedDateWeekdayLabel}）`"
          >
            <template #actions>
              <AppButton size="sm" variant="ghost" @click="selectDate(venueToday)">
                回到今天
              </AppButton>
            </template>
          </AppInlineAlert>

          <!-- Special Date Remark -->
          <AppInlineAlert
            v-if="selectedDateSchedule.isSpecialDate && selectedDateSchedule.remark"
            tone="info"
            compact
            :description="`当日特殊营业说明：${selectedDateSchedule.remark}`"
          />

          <!-- 2D Court × Hour Visual Booking Matrix -->
          <BookingSlotMatrix
            :courts="availabilityCourts"
            :loading="loadingAvailability"
            :error="availabilityError"
            :is-open="selectedDateSchedule.isOpen"
            :closed-reason="selectedDateSchedule.closedReason"
            :is-paused="isPaused"
            :is-beyond-booking-window="isBeyondBookingWindow"
            :selected-court-id="selectedCourtId"
            :selected-slot-starts="selectedSlotStarts"
            @slot-click="handleMatrixSlotClick"
            @retry="fetchAvailability"
          />

          <!-- Collapsible Venue Operating Hours & Special Dates -->
          <div class="rounded-card border border-border-subtle bg-surface overflow-hidden">
            <button
              type="button"
              class="flex w-full items-center justify-between px-4 py-3 text-left text-[13px] font-medium text-ink hover:bg-surface-subtle transition-colors"
              :aria-expanded="scheduleDisclosureOpen"
              @click="scheduleDisclosureOpen = !scheduleDisclosureOpen"
            >
              <span>常规营业时间与特殊日期公告（{{ specialDates.length }} 条特殊安排）</span>
              <ChevronDown
                class="h-4 w-4 text-ink-muted transition-transform duration-150"
                :class="scheduleDisclosureOpen ? 'rotate-180' : ''"
                :stroke-width="1.5"
                aria-hidden="true"
              />
            </button>

            <div
              v-if="scheduleDisclosureOpen"
              class="border-t border-border-subtle p-4 space-y-5 text-[13px]"
            >
              <div>
                <h3 class="text-xs font-semibold text-ink-secondary mb-2.5">常规周一至周日排期</h3>
                <div v-if="sortedSchedules.length === 0" class="text-xs text-ink-muted">
                  暂未公布常规周排期。
                </div>
                <div v-else class="grid grid-cols-2 gap-2">
                  <div
                    v-for="row in sortedSchedules"
                    :key="row.weekday"
                    class="flex items-center justify-between rounded-control border border-border-subtle bg-surface-subtle px-3 py-2 text-xs"
                  >
                    <span class="font-medium text-ink">{{ WEEKDAY_LABEL_MAP[row.weekday] }}</span>
                    <span v-if="row.isOpen" class="text-ink-secondary num-tabular">
                      {{ row.openTime }}–{{ row.closeTime }}（{{ calculateHourlySlots(row.openTime, row.closeTime) }}小时）
                    </span>
                    <span v-else class="text-ink-muted">常规休馆</span>
                  </div>
                </div>
              </div>

              <div v-if="specialDates.length > 0">
                <h3 class="text-xs font-semibold text-ink-secondary mb-2.5">特殊日期营业安排</h3>
                <div class="rounded-control border border-border-subtle overflow-hidden">
                  <table class="w-full text-left text-xs border-collapse">
                    <thead>
                      <tr class="border-b border-border-subtle bg-surface-subtle text-ink-muted">
                        <th class="px-3 py-2 font-medium">日期</th>
                        <th class="px-3 py-2 font-medium">安排</th>
                        <th class="px-3 py-2 font-medium">备注</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr
                        v-for="item in specialDates"
                        :key="item.businessDate"
                        class="border-b border-border-subtle last:border-b-0"
                      >
                        <td class="px-3 py-2 font-medium text-ink num-tabular whitespace-nowrap">
                          {{ item.businessDate }}（{{ formatBusinessDateWeekday(item.businessDate) }}）
                        </td>
                        <td class="px-3 py-2 whitespace-nowrap">
                          <span v-if="item.isOpen" class="text-status-success-text num-tabular">
                            特殊营业 {{ item.openTime }}–{{ item.closeTime }}
                          </span>
                          <span v-else class="text-status-danger-text">全天闭馆</span>
                        </td>
                        <td class="px-3 py-2 text-ink-secondary">{{ item.remark || '—' }}</td>
                      </tr>
                    </tbody>
                  </table>
                </div>
              </div>
            </div>
          </div>
        </div>

        <!-- Right 4 Cols: Sticky Real-Time Booking Summary Rail -->
        <aside class="col-span-4 sticky top-20 space-y-4">
          <div class="rounded-card border border-border-default bg-surface p-5 space-y-4">
            <div class="flex items-center justify-between gap-2 border-b border-border-subtle pb-3">
              <h2 class="text-[15px] font-semibold text-ink">预约清单</h2>
              <button
                v-if="selectedSlotsList.length > 0"
                type="button"
                class="text-xs font-medium text-ink-muted hover:text-ink transition-colors"
                @click="clearSelectedSlots"
              >
                清空选择
              </button>
            </div>

            <!-- Selected Details -->
            <div v-if="selectedSlotsList.length > 0" class="space-y-3 text-[13px]">
              <dl class="space-y-2">
                <div class="flex items-center justify-between gap-2">
                  <dt class="text-ink-muted">场地</dt>
                  <dd class="font-medium text-ink">{{ selectedCourtDisplayName }}</dd>
                </div>
                <div class="flex items-center justify-between gap-2">
                  <dt class="text-ink-muted">预约日期</dt>
                  <dd class="font-medium text-ink num-tabular">
                    {{ selectedDate }}（{{ selectedDateWeekdayLabel }}）
                  </dd>
                </div>
                <div class="flex items-center justify-between gap-2">
                  <dt class="text-ink-muted">连续时段</dt>
                  <dd class="font-medium text-ink num-tabular">
                    {{ selectedRangeText }}（{{ selectedSlotsList.length }} 小时）
                  </dd>
                </div>
              </dl>

              <!-- Per-slot Price Breakdown -->
              <div class="border-t border-border-subtle pt-3 space-y-1.5">
                <div class="text-xs font-medium text-ink-muted">逐片单价明细</div>
                <div
                  v-for="slot in selectedSlotsList"
                  :key="slot.slotStartAtUtc"
                  class="flex items-center justify-between text-xs text-ink-secondary"
                >
                  <span class="num-tabular">{{ slot.startTime }}–{{ slot.endTime }}</span>
                  <span class="font-medium text-ink num-tabular">
                    {{ formatConsumerPrice(slot.unitAmount ?? 0) }}
                  </span>
                </div>
              </div>

              <!-- Total Amount -->
              <div class="flex items-baseline justify-between border-t border-border-subtle pt-3">
                <span class="text-xs font-medium text-ink-secondary">订单应付总额</span>
                <span class="text-2xl font-semibold text-ink num-tabular">
                  {{ formatConsumerPrice(selectedTotalAmount) }}
                </span>
              </div>
            </div>

            <!-- Unselected Guidance -->
            <div v-else class="py-5 text-center space-y-1">
              <p class="text-[13px] font-medium text-ink-secondary">尚未选择预约时段</p>
              <p class="text-xs text-ink-muted">
                在左侧矩阵点击任意可约时段，支持同场地连续选择 1–4 小时。
              </p>
            </div>

            <!-- Inline Submission Error (with direct recovery link for unpaid limit) -->
            <AppInlineAlert v-if="submitError" tone="danger" compact :description="submitError">
              <template v-if="unpaidLimitConflict" #actions>
                <AppButton size="sm" variant="secondary" @click="goToMyOrders">
                  去处理待支付订单
                </AppButton>
              </template>
            </AppInlineAlert>

            <!-- Primary Single Conversion CTA -->
            <AppButton
              variant="primary"
              size="lg"
              block
              :disabled="!canSubmitBooking"
              :loading="submittingBooking"
              @click="handleOpenConfirm"
            >
              <template v-if="canSubmitBooking">
                {{ bookingActionButtonText }} · {{ formatConsumerPrice(selectedTotalAmount) }}
              </template>
              <template v-else>
                {{ bookingActionButtonText }}
              </template>
            </AppButton>

            <!-- Real v1.0 Policy Notes -->
            <div class="flex items-start gap-2 rounded-control bg-surface-subtle px-3 py-2.5 text-[11px] text-ink-muted leading-relaxed">
              <ShieldCheck class="h-3.5 w-3.5 shrink-0 text-ink-secondary mt-0.5" :stroke-width="1.5" aria-hidden="true" />
              <div>
                锁定场地后请在 <strong class="font-medium text-ink-secondary num-tabular">15 分钟</strong>内完成支付；已确认预约在开场前 <strong class="font-medium text-ink-secondary num-tabular">2 小时</strong>以上支持整笔免费取消与全额原路退款。
              </div>
            </div>
          </div>
        </aside>
      </section>
    </template>

    <!-- Booking Confirmation Modal (Pre-Lock Summary) -->
    <AppModal
      v-model:open="confirmModalOpen"
      title="核对并确认预约"
      subtitle="确认后将为您锁定场地 15 分钟并生成待支付订单"
      width="sm"
      :busy="submittingBooking"
    >
      <dl class="space-y-2.5 text-[13px]">
        <div class="flex justify-between gap-3">
          <dt class="text-ink-muted">场馆</dt>
          <dd class="font-medium text-ink text-right">{{ venue?.venueName }}</dd>
        </div>
        <div class="flex justify-between gap-3">
          <dt class="text-ink-muted">项目与场地</dt>
          <dd class="font-medium text-ink text-right">{{ selectedSportLabel }} · {{ selectedCourtDisplayName }}</dd>
        </div>
        <div class="flex justify-between gap-3">
          <dt class="text-ink-muted">预约时间</dt>
          <dd class="font-medium text-ink text-right num-tabular">
            {{ selectedDate }} {{ selectedRangeText }}（{{ selectedSlotsList.length }} 小时）
          </dd>
        </div>
        <div class="flex items-baseline justify-between gap-3 border-t border-border-subtle pt-3">
          <dt class="text-ink-secondary font-medium">预计应付总额</dt>
          <dd class="text-xl font-semibold text-ink num-tabular">
            {{ formatConsumerPrice(selectedTotalAmount) }}
          </dd>
        </div>
      </dl>

      <template #footer>
        <AppButton variant="ghost" :disabled="submittingBooking" @click="confirmModalOpen = false">
          返回调整
        </AppButton>
        <AppButton variant="primary" :loading="submittingBooking" @click="handleConfirmSubmit">
          确认锁场并下单
        </AppButton>
      </template>
    </AppModal>

    <!-- 202 Pending Order Convergence Modal -->
    <AppModal
      v-model:open="pendingModalOpen"
      title="订单生成确认中"
      subtitle="系统已为您占片，正在同步最终订单状态"
      width="md"
      @close="stopPendingPolling"
    >
      <div class="space-y-4">
        <AppInlineAlert tone="info" :description="pendingStatusMessage" />

        <dl
          v-if="pendingBookingResult"
          class="space-y-2.5 rounded-card border border-border-subtle bg-surface-subtle p-4 text-[13px]"
        >
          <div class="flex items-center justify-between gap-2">
            <dt class="text-ink-muted">当前状态</dt>
            <dd>
              <StatusBadge
                v-if="pendingStatusBadge"
                :label="pendingStatusBadge.label"
                :tone="pendingStatusBadge.tone"
              />
            </dd>
          </div>
          <div class="flex justify-between gap-2">
            <dt class="text-ink-muted">场馆与场地</dt>
            <dd class="font-medium text-ink">
              {{ pendingBookingResult.venueNameSnapshot }} · {{ pendingBookingResult.courtCodeSnapshot }}
            </dd>
          </div>
          <div class="flex justify-between gap-2">
            <dt class="text-ink-muted">预约日期与时段</dt>
            <dd class="font-medium text-ink num-tabular">
              {{ pendingBookingResult.businessDate }}
              <template v-if="pendingBookingResult.slots.length > 0">
                {{
                  formatUtcSlotInVenueZone(
                    pendingBookingResult.slots[0]!.slotStartAtUtc,
                    pendingBookingResult.slots[pendingBookingResult.slots.length - 1]!.slotEndAtUtc,
                    pendingBookingResult.venueZoneId,
                  )
                }}
              </template>
            </dd>
          </div>
          <div class="flex justify-between gap-2">
            <dt class="text-ink-muted">报价总额</dt>
            <dd class="font-semibold text-ink num-tabular">
              {{ formatConsumerPrice(pendingBookingResult.quotedTotalAmount) }}
            </dd>
          </div>
        </dl>
      </div>

      <template #footer>
        <AppButton variant="ghost" @click="goToMyBookings">前往我的预约</AppButton>
        <AppButton variant="primary" :loading="pendingPolling" @click="pollPendingOnce(true)">
          立即刷新状态
        </AppButton>
      </template>
    </AppModal>
  </div>
</template>

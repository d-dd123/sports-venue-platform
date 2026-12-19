<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { CalendarOff, Check, ChevronLeft, ChevronRight, RefreshCw } from 'lucide-vue-next';
import AppButton from '@/components/ui/AppButton.vue';
import AppEmptyState from '@/components/ui/AppEmptyState.vue';
import AppInlineAlert from '@/components/ui/AppInlineAlert.vue';
import AppSkeleton from '@/components/ui/AppSkeleton.vue';
import { resolveSlotCellMeta } from '@/domain/statusRegistry';
import type { AvailabilitySlotItem, CourtAvailabilityItem } from '@/types/availability';
import { formatCourtDisplayName } from '@/types/court';

const props = defineProps<{
  courts: CourtAvailabilityItem[];
  loading: boolean;
  error: string;
  isOpen: boolean;
  closedReason: string;
  isPaused: boolean;
  isBeyondBookingWindow: boolean;
  selectedCourtId: string | null;
  selectedSlotStarts: string[];
}>();

const emit = defineEmits<{
  (e: 'slot-click', payload: { court: CourtAvailabilityItem; slot: AvailabilitySlotItem; index: number }): void;
  (e: 'retry'): void;
}>();

/** Unified sorted hourly columns across all courts for the 2D matrix */
const timeColumns = computed<Array<{ startTime: string; endTime: string }>>(() => {
  const map = new Map<string, string>();
  for (const court of props.courts) {
    for (const slot of court.slots) {
      if (!map.has(slot.startTime)) {
        map.set(slot.startTime, slot.endTime);
      }
    }
  }
  return [...map.entries()]
    .sort((a, b) => a[0].localeCompare(b[0]))
    .map(([startTime, endTime]) => ({ startTime, endTime }));
});

interface MatrixCell {
  startTime: string;
  found: { slot: AvailabilitySlotItem; index: number } | null;
}

interface MatrixRow {
  court: CourtAvailabilityItem;
  availableCount: number;
  cells: MatrixCell[];
}

const matrixRows = computed<MatrixRow[]>(() =>
  props.courts.map((court) => {
    const slotMap = new Map<string, { slot: AvailabilitySlotItem; index: number }>();
    let availableCount = 0;
    court.slots.forEach((slot, index) => {
      slotMap.set(slot.startTime, { slot, index });
      if (slot.status === 'AVAILABLE') availableCount += 1;
    });
    return {
      court,
      availableCount,
      cells: timeColumns.value.map((col) => ({
        startTime: col.startTime,
        found: slotMap.get(col.startTime) ?? null,
      })),
    };
  }),
);

function isSelected(courtId: string, startTime: string): boolean {
  return props.selectedCourtId === courtId && props.selectedSlotStarts.includes(startTime);
}

function isInteractive(slot: AvailabilitySlotItem): boolean {
  return slot.status === 'AVAILABLE' && !props.isPaused && !props.isBeyondBookingWindow;
}

function formatCompactPrice(amount: number | null | undefined): string {
  if (amount === null || amount === undefined) return '—';
  const num = Number(amount);
  return Number.isInteger(num) ? `¥${num}` : `¥${num.toFixed(2)}`;
}

function cellClasses(courtId: string, slot: AvailabilitySlotItem): string {
  if (isSelected(courtId, slot.startTime)) {
    return 'bg-brand text-white border-brand font-semibold';
  }
  if (slot.status === 'AVAILABLE') {
    if (props.isBeyondBookingWindow) {
      return 'bg-slot-browse text-ink-secondary border-dashed border-border-strong cursor-default';
    }
    if (props.isPaused) {
      return 'bg-status-warning-bg text-status-warning-text border-status-warning-border cursor-not-allowed';
    }
    return 'bg-surface text-ink border-border-default hover:bg-brand-soft hover:border-brand hover:text-brand active:bg-brand-soft-active';
  }
  if (slot.status === 'BOOKED') {
    return 'slot-booked-pattern text-ink-muted border-slot-booked-border cursor-not-allowed';
  }
  if (slot.unavailableReason === 'VENUE_PAUSED') {
    return 'bg-status-warning-bg text-status-warning-text border-status-warning-border cursor-not-allowed';
  }
  if (slot.unavailableReason === 'NO_PRICE') {
    return 'bg-surface-subtle text-ink-muted border-dashed border-border-strong cursor-not-allowed';
  }
  return 'bg-surface-subtle text-ink-disabled border-border-subtle cursor-not-allowed';
}

const scrollContainerRef = ref<HTMLDivElement | null>(null);
const canScrollLeft = ref(false);
const canScrollRight = ref(false);

function updateScrollHints(): void {
  const el = scrollContainerRef.value;
  if (!el) {
    canScrollLeft.value = false;
    canScrollRight.value = false;
    return;
  }
  canScrollLeft.value = el.scrollLeft > 4;
  canScrollRight.value = el.scrollLeft + el.clientWidth < el.scrollWidth - 4;
}

function scrollMatrixBy(delta: number): void {
  const el = scrollContainerRef.value;
  if (!el) return;
  el.scrollBy({ left: delta, behavior: 'smooth' });
}

function scrollToFirstAvailableColumn(): void {
  const el = scrollContainerRef.value;
  if (!el || timeColumns.value.length === 0) return;

  let firstAvailColIndex = -1;
  for (let colIdx = 0; colIdx < timeColumns.value.length; colIdx += 1) {
    const startTime = timeColumns.value[colIdx]?.startTime;
    if (!startTime) continue;
    const hasAvailable = props.courts.some((c) =>
      c.slots.some((s) => s.startTime === startTime && s.status === 'AVAILABLE'),
    );
    if (hasAvailable) {
      firstAvailColIndex = colIdx;
      break;
    }
  }

  if (firstAvailColIndex > 0) {
    // Keep 1 context column before the first bookable hour so user sees the past -> available transition
    const targetIndex = Math.max(0, firstAvailColIndex - 1);
    el.scrollLeft = targetIndex * 86;
  } else {
    el.scrollLeft = 0;
  }
  updateScrollHints();
}

watch(
  [() => props.courts, () => props.loading],
  async ([, isLoading]) => {
    if (isLoading) return;
    await nextTick();
    scrollToFirstAvailableColumn();
  },
  { immediate: true },
);

onMounted(() => {
  window.addEventListener('resize', updateScrollHints);
});

onBeforeUnmount(() => {
  window.removeEventListener('resize', updateScrollHints);
});

function handleCellClick(court: CourtAvailabilityItem, slot: AvailabilitySlotItem, index: number): void {
  if (!isInteractive(slot)) return;
  emit('slot-click', { court, slot, index });
}
</script>

<template>
  <div class="rounded-card border border-border-subtle bg-surface overflow-hidden">
    <!-- Legend & Guidance Bar -->
    <div
      class="flex flex-wrap items-center justify-between gap-3 border-b border-border-subtle bg-surface-subtle px-4 py-2.5 text-xs text-ink-secondary"
    >
      <div class="flex flex-wrap items-center gap-x-4 gap-y-1.5">
        <span class="inline-flex items-center gap-1.5">
          <span class="h-3 w-3 rounded-[3px] border border-border-strong bg-surface" aria-hidden="true" />
          <span>可选</span>
        </span>
        <span class="inline-flex items-center gap-1.5">
          <span class="h-3 w-3 rounded-[3px] bg-brand" aria-hidden="true" />
          <span>已选（同场连选 1–4 时）</span>
        </span>
        <span class="inline-flex items-center gap-1.5">
          <span class="h-3 w-3 rounded-[3px] border border-border-default slot-booked-pattern" aria-hidden="true" />
          <span>已订</span>
        </span>
        <span class="inline-flex items-center gap-1.5">
          <span class="h-3 w-3 rounded-[3px] border border-dashed border-border-strong bg-surface-subtle" aria-hidden="true" />
          <span>不可约 / 未定价</span>
        </span>
      </div>
      <div class="flex items-center gap-2">
        <span class="text-[11px] text-ink-muted">
          {{ isBeyondBookingWindow ? '远期仅支持查看报价，暂不可下单' : '点击同场地相邻整点即可连选或收缩' }}
        </span>
        <div
          v-if="!loading && courts.length > 0 && (canScrollLeft || canScrollRight)"
          class="inline-flex items-center gap-1"
        >
          <button
            type="button"
            class="inline-flex h-6 w-6 items-center justify-center rounded border border-border-default bg-surface text-ink-secondary hover:bg-surface-hover hover:text-ink disabled:opacity-40"
            :disabled="!canScrollLeft"
            aria-label="向左查看更早时段"
            @click="scrollMatrixBy(-258)"
          >
            <ChevronLeft class="h-3.5 w-3.5" :stroke-width="1.75" />
          </button>
          <button
            type="button"
            class="inline-flex h-6 w-6 items-center justify-center rounded border border-border-default bg-surface text-ink-secondary hover:bg-surface-hover hover:text-ink disabled:opacity-40"
            :disabled="!canScrollRight"
            aria-label="向右查看更晚时段"
            @click="scrollMatrixBy(258)"
          >
            <ChevronRight class="h-3.5 w-3.5" :stroke-width="1.75" />
          </button>
        </div>
      </div>
    </div>

    <!-- Loading Skeleton -->
    <div v-if="loading" class="p-4 space-y-3">
      <div class="grid grid-cols-8 gap-2">
        <AppSkeleton v-for="i in 8" :key="`h-${i}`" height="24px" rounded="sm" />
      </div>
      <div v-for="r in 3" :key="`r-${r}`" class="grid grid-cols-8 gap-2">
        <AppSkeleton v-for="c in 8" :key="`c-${r}-${c}`" height="48px" rounded="md" />
      </div>
    </div>

    <!-- Error + Retry -->
    <div v-else-if="error" class="p-5">
      <AppInlineAlert tone="danger" title="获取可预约时段失败" :description="error">
        <template #actions>
          <AppButton size="sm" variant="secondary" @click="emit('retry')">
            <template #icon><RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" /></template>
            重试
          </AppButton>
        </template>
      </AppInlineAlert>
    </div>

    <!-- Closed Day -->
    <AppEmptyState
      v-else-if="!isOpen"
      title="当日暂不对外营业"
      :description="closedReason || '请选择其他营业日期查看可约时段。'"
    >
      <template #icon>
        <CalendarOff class="h-5 w-5" :stroke-width="1.5" />
      </template>
    </AppEmptyState>

    <!-- No Active Courts -->
    <AppEmptyState
      v-else-if="courts.length === 0 || timeColumns.length === 0"
      title="该项目暂无可约场地"
      description="当前运动项目暂无启用场地或当日暂无有效排期，请切换其他运动项目或日期。"
    />

    <!-- Loaded Matrix: True 2D Court × Hour Matrix -->
    <div
      v-else
      ref="scrollContainerRef"
      class="overflow-x-auto"
      @scroll="updateScrollHints"
    >
        <table class="w-full border-separate border-spacing-1 p-3 min-w-max">
          <thead>
            <tr>
              <th
                scope="col"
                class="sticky left-0 z-10 bg-surface pr-2 text-left text-xs font-medium text-ink-muted w-[124px] min-w-[124px]"
              >
                场地 / 时段
              </th>
              <th
                v-for="col in timeColumns"
                :key="col.startTime"
                scope="col"
                class="pb-1.5 text-center text-xs font-medium text-ink-secondary num-tabular w-[82px] min-w-[82px]"
              >
                <div>{{ col.startTime }}</div>
                <div class="text-[10px] font-normal text-ink-muted">{{ col.endTime }}</div>
              </th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in matrixRows" :key="row.court.courtId">
              <th
                scope="row"
                class="sticky left-0 z-10 bg-surface pr-2 py-0.5 text-left align-middle"
              >
                <div
                  :class="[
                    'rounded-control border px-2.5 py-2 transition-colors',
                    selectedCourtId === row.court.courtId && selectedSlotStarts.length > 0
                      ? 'border-brand-border bg-brand-soft'
                      : 'border-border-subtle bg-surface-subtle',
                  ]"
                >
                  <div class="text-xs font-semibold text-ink truncate max-w-[104px]">
                    {{ formatCourtDisplayName(row.court.sportType, row.court.courtCode) }}
                  </div>
                  <div class="mt-0.5 text-[11px] text-ink-muted num-tabular">
                    可约 {{ row.availableCount }} 片
                  </div>
                </div>
              </th>
              <td v-for="cell in row.cells" :key="`${row.court.courtId}-${cell.startTime}`" class="p-0">
                <template v-if="cell.found">
                  <button
                    type="button"
                    :disabled="!isInteractive(cell.found.slot)"
                    :aria-pressed="isSelected(row.court.courtId, cell.found.slot.startTime)"
                    :aria-label="`${formatCourtDisplayName(row.court.sportType, row.court.courtCode)} ${cell.found.slot.startTime}至${cell.found.slot.endTime} ${cell.found.slot.status === 'AVAILABLE' ? formatCompactPrice(cell.found.slot.unitAmount) : resolveSlotCellMeta(cell.found.slot.status, cell.found.slot.unavailableReason).description}`"
                    :class="[
                      'relative flex h-[52px] w-full flex-col items-center justify-center rounded-control border text-xs transition-colors duration-120',
                      cellClasses(row.court.courtId, cell.found.slot),
                    ]"
                    @click="handleCellClick(row.court, cell.found.slot, cell.found.index)"
                  >
                    <Check
                      v-if="isSelected(row.court.courtId, cell.found.slot.startTime)"
                      class="absolute top-1 right-1 h-3 w-3 text-white"
                      :stroke-width="2.25"
                      aria-hidden="true"
                    />
                    <template v-if="cell.found.slot.status === 'AVAILABLE'">
                      <span class="font-semibold num-tabular text-[13px] leading-tight">
                        {{ formatCompactPrice(cell.found.slot.unitAmount) }}
                      </span>
                      <span
                        class="text-[10px] mt-0.5 leading-none"
                        :class="isSelected(row.court.courtId, cell.found.slot.startTime) ? 'text-white/90' : 'text-ink-muted'"
                      >
                        {{ isSelected(row.court.courtId, cell.found.slot.startTime) ? '已选' : isBeyondBookingWindow ? '仅浏览' : '可选' }}
                      </span>
                    </template>
                    <template v-else>
                      <span class="text-[11px] font-medium">
                        {{ resolveSlotCellMeta(cell.found.slot.status, cell.found.slot.unavailableReason).shortLabel }}
                      </span>
                    </template>
                  </button>
                </template>
                <div
                  v-else
                  class="flex h-[52px] w-full items-center justify-center rounded-control border border-border-subtle bg-surface-subtle text-[11px] text-ink-disabled"
                >
                  —
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useId, watch } from 'vue';
import { Calendar, ChevronLeft, ChevronRight, Clock, X } from 'lucide-vue-next';

export type DatePickerMode = 'date' | 'time' | 'date-range';

const props = withDefaults(
  defineProps<{
    modelValue: string | [string, string] | null | undefined;
    mode?: DatePickerMode;
    label?: string;
    placeholder?: string;
    min?: string;
    max?: string;
    stepMinutes?: number;
    clearable?: boolean;
    disabled?: boolean;
    error?: string;
    hint?: string;
    required?: boolean;
    size?: 'sm' | 'md' | 'lg';
    id?: string;
  }>(),
  {
    mode: 'date',
    label: '',
    placeholder: '',
    min: undefined,
    max: undefined,
    stepMinutes: 60,
    clearable: false,
    disabled: false,
    error: '',
    hint: '',
    required: false,
    size: 'md',
    id: undefined,
  },
);

const emit = defineEmits<{
  (e: 'update:modelValue', value: string | [string, string]): void;
  (e: 'change', value: string | [string, string]): void;
}>();

const autoId = useId();
const pickerId = computed(() => props.id || `app-datepicker-${autoId}`);
const rootRef = ref<HTMLElement | null>(null);
const open = ref(false);

const todayStr = computed(() => {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
});

function parseDateParts(dateStr: string | undefined): { year: number; month: number } {
  if (dateStr && /^\d{4}-\d{2}-\d{2}$/.test(dateStr)) {
    const [y, m] = dateStr.split('-').map(Number);
    if (y && m) return { year: y, month: m - 1 };
  }
  const now = new Date();
  return { year: now.getFullYear(), month: now.getMonth() };
}

const initialSeed = computed(() => {
  if (Array.isArray(props.modelValue)) return props.modelValue[0] || todayStr.value;
  return props.modelValue || todayStr.value;
});

const viewYear = ref(parseDateParts(initialSeed.value).year);
const viewMonth = ref(parseDateParts(initialSeed.value).month);
const rangeDraftStart = ref<string>('');
const rangeHoverDate = ref<string>('');

watch(open, (isOpen) => {
  if (isOpen && props.mode !== 'time') {
    const seed = parseDateParts(initialSeed.value);
    viewYear.value = seed.year;
    viewMonth.value = seed.month;
    rangeDraftStart.value = '';
    rangeHoverDate.value = '';
  }
});

const controlHeightStyle = computed(() => {
  if (props.size === 'sm') return { height: 'var(--control-height-sm)' };
  if (props.size === 'lg') return { height: 'var(--control-height-lg)' };
  return { height: 'var(--control-height-md)' };
});

const displayText = computed(() => {
  if (props.mode === 'date-range') {
    if (Array.isArray(props.modelValue) && (props.modelValue[0] || props.modelValue[1])) {
      return `${props.modelValue[0] || '开始日期'} 至 ${props.modelValue[1] || '结束日期'}`;
    }
    return '';
  }
  return typeof props.modelValue === 'string' ? props.modelValue : '';
});

const resolvedPlaceholder = computed(() => {
  if (props.placeholder) return props.placeholder;
  if (props.mode === 'time') return '选择时间';
  if (props.mode === 'date-range') return '选择日期范围';
  return '选择日期';
});

const showClear = computed(() => props.clearable && !props.disabled && Boolean(displayText.value));

const weekdayHeaders = ['一', '二', '三', '四', '五', '六', '日'];

interface CalendarCell {
  dateStr: string;
  day: number;
  inMonth: boolean;
  disabled: boolean;
}

const calendarCells = computed<CalendarCell[]>(() => {
  const firstDay = new Date(viewYear.value, viewMonth.value, 1);
  const startWeekday = (firstDay.getDay() + 6) % 7; // Monday = 0
  const daysInMonth = new Date(viewYear.value, viewMonth.value + 1, 0).getDate();
  const prevMonthDays = new Date(viewYear.value, viewMonth.value, 0).getDate();
  const cells: CalendarCell[] = [];

  const fmt = (y: number, m: number, d: number): string => {
    const dt = new Date(y, m, d);
    return `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, '0')}-${String(dt.getDate()).padStart(2, '0')}`;
  };

  const isOutOfBounds = (dateStr: string): boolean => {
    if (props.min && dateStr < props.min) return true;
    if (props.max && dateStr > props.max) return true;
    return false;
  };

  for (let i = startWeekday - 1; i >= 0; i -= 1) {
    const day = prevMonthDays - i;
    const dateStr = fmt(viewYear.value, viewMonth.value - 1, day);
    cells.push({ dateStr, day, inMonth: false, disabled: isOutOfBounds(dateStr) });
  }
  for (let d = 1; d <= daysInMonth; d += 1) {
    const dateStr = fmt(viewYear.value, viewMonth.value, d);
    cells.push({ dateStr, day: d, inMonth: true, disabled: isOutOfBounds(dateStr) });
  }
  while (cells.length < 42) {
    const nextDay = cells.length - (startWeekday + daysInMonth) + 1;
    const dateStr = fmt(viewYear.value, viewMonth.value + 1, nextDay);
    cells.push({ dateStr, day: nextDay, inMonth: false, disabled: isOutOfBounds(dateStr) });
  }
  return cells;
});

const timeOptions = computed<string[]>(() => {
  const step = Math.max(15, props.stepMinutes);
  const items: string[] = [];
  for (let mins = 0; mins < 24 * 60; mins += step) {
    const h = String(Math.floor(mins / 60)).padStart(2, '0');
    const m = String(mins % 60).padStart(2, '0');
    const val = `${h}:${m}`;
    if (props.min && val < props.min) continue;
    if (props.max && val > props.max) continue;
    items.push(val);
  }
  return items;
});

function shiftMonth(delta: number): void {
  const next = new Date(viewYear.value, viewMonth.value + delta, 1);
  viewYear.value = next.getFullYear();
  viewMonth.value = next.getMonth();
}

function isDateSelected(dateStr: string): boolean {
  if (props.mode === 'date') return props.modelValue === dateStr;
  if (props.mode === 'date-range') {
    if (rangeDraftStart.value) return rangeDraftStart.value === dateStr;
    if (Array.isArray(props.modelValue)) {
      return props.modelValue[0] === dateStr || props.modelValue[1] === dateStr;
    }
  }
  return false;
}

function isInRange(dateStr: string): boolean {
  if (props.mode !== 'date-range') return false;
  let start = '';
  let end = '';
  if (rangeDraftStart.value && rangeHoverDate.value) {
    start = rangeDraftStart.value < rangeHoverDate.value ? rangeDraftStart.value : rangeHoverDate.value;
    end = rangeDraftStart.value < rangeHoverDate.value ? rangeHoverDate.value : rangeDraftStart.value;
  } else if (Array.isArray(props.modelValue) && props.modelValue[0] && props.modelValue[1]) {
    start = props.modelValue[0];
    end = props.modelValue[1];
  }
  return Boolean(start && end && dateStr > start && dateStr < end);
}

function handleDayClick(cell: CalendarCell): void {
  if (cell.disabled) return;
  if (props.mode === 'date') {
    emit('update:modelValue', cell.dateStr);
    emit('change', cell.dateStr);
    open.value = false;
    return;
  }
  if (!rangeDraftStart.value) {
    rangeDraftStart.value = cell.dateStr;
  } else {
    const start = rangeDraftStart.value <= cell.dateStr ? rangeDraftStart.value : cell.dateStr;
    const end = rangeDraftStart.value <= cell.dateStr ? cell.dateStr : rangeDraftStart.value;
    rangeDraftStart.value = '';
    emit('update:modelValue', [start, end]);
    emit('change', [start, end]);
    open.value = false;
  }
}

function selectToday(): void {
  const t = todayStr.value;
  if ((props.min && t < props.min) || (props.max && t > props.max)) return;
  if (props.mode === 'date') {
    emit('update:modelValue', t);
    emit('change', t);
    open.value = false;
  } else if (props.mode === 'date-range') {
    emit('update:modelValue', [t, t]);
    emit('change', [t, t]);
    open.value = false;
  }
}

function handleTimeClick(timeVal: string): void {
  emit('update:modelValue', timeVal);
  emit('change', timeVal);
  open.value = false;
}

function handleClear(): void {
  const emptyVal: string | [string, string] = props.mode === 'date-range' ? ['', ''] : '';
  emit('update:modelValue', emptyVal);
  emit('change', emptyVal);
  open.value = false;
}

function handleDocumentClick(event: MouseEvent): void {
  if (rootRef.value && !rootRef.value.contains(event.target as Node)) {
    open.value = false;
  }
}

function handleKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape') open.value = false;
}

onMounted(() => {
  document.addEventListener('click', handleDocumentClick);
});

onBeforeUnmount(() => {
  document.removeEventListener('click', handleDocumentClick);
});
</script>

<template>
  <div ref="rootRef" class="relative w-full" @keydown="handleKeydown">
    <label v-if="label" :for="pickerId" class="mb-1.5 block text-xs font-medium text-ink">
      <span>{{ label }}</span>
      <span v-if="required" class="ml-0.5 text-status-danger-text" aria-hidden="true">*</span>
    </label>

    <button
      :id="pickerId"
      type="button"
      :disabled="disabled"
      :aria-expanded="open"
      :style="controlHeightStyle"
      :class="[
        'flex w-full items-center justify-between gap-2 rounded-control border bg-surface px-3 text-left text-[13px] transition-colors duration-120',
        error
          ? 'border-status-danger-solid'
          : open
            ? 'border-brand'
            : 'border-border-control hover:border-ink-secondary',
        disabled ? 'bg-surface-subtle text-ink-disabled cursor-not-allowed' : 'text-ink',
      ]"
      @click="!disabled && (open = !open)"
    >
      <span class="flex items-center gap-2 min-w-0">
        <Clock v-if="mode === 'time'" class="h-3.5 w-3.5 shrink-0 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
        <Calendar v-else class="h-3.5 w-3.5 shrink-0 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
        <span :class="['truncate num-tabular', displayText ? 'text-ink' : 'text-ink-placeholder']">
          {{ displayText || resolvedPlaceholder }}
        </span>
      </span>

      <span
        v-if="showClear"
        role="button"
        tabindex="-1"
        class="flex h-4 w-4 shrink-0 items-center justify-center rounded text-ink-muted hover:bg-surface-hover hover:text-ink"
        aria-label="清除日期"
        @click.stop="handleClear"
      >
        <X class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
      </span>
    </button>

    <!-- Date / Date Range Calendar Popover -->
    <div
      v-if="open && mode !== 'time'"
      class="absolute right-0 mt-1.5 w-[280px] rounded-card border border-border-default bg-surface p-3"
      :style="{ boxShadow: 'var(--shadow-popover)', zIndex: 'var(--z-popover)' }"
    >
      <div class="mb-2.5 flex items-center justify-between">
        <button
          type="button"
          class="flex h-7 w-7 items-center justify-center rounded-control text-ink-secondary hover:bg-surface-hover hover:text-ink"
          aria-label="上一月"
          @click="shiftMonth(-1)"
        >
          <ChevronLeft class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
        </button>
        <span class="text-xs font-semibold text-ink num-tabular">
          {{ viewYear }} 年 {{ String(viewMonth + 1).padStart(2, '0') }} 月
        </span>
        <button
          type="button"
          class="flex h-7 w-7 items-center justify-center rounded-control text-ink-secondary hover:bg-surface-hover hover:text-ink"
          aria-label="下一月"
          @click="shiftMonth(1)"
        >
          <ChevronRight class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
        </button>
      </div>

      <div class="grid grid-cols-7 gap-0.5 text-center text-[11px] font-medium text-ink-muted mb-1">
        <span v-for="w in weekdayHeaders" :key="w" class="py-1">{{ w }}</span>
      </div>

      <div class="grid grid-cols-7 gap-0.5">
        <button
          v-for="cell in calendarCells"
          :key="cell.dateStr"
          type="button"
          :disabled="cell.disabled"
          :class="[
            'flex h-8 w-full items-center justify-center rounded-control text-xs num-tabular transition-colors duration-120',
            cell.disabled
              ? 'text-ink-disabled cursor-not-allowed'
              : isDateSelected(cell.dateStr)
                ? 'bg-brand text-white font-semibold'
                : isInRange(cell.dateStr)
                  ? 'bg-brand-soft text-brand font-medium'
                  : cell.dateStr === todayStr
                    ? 'border border-brand-border text-brand font-semibold hover:bg-brand-soft'
                    : cell.inMonth
                      ? 'text-ink hover:bg-surface-hover'
                      : 'text-ink-muted/60 hover:bg-surface-hover',
          ]"
          @mouseenter="rangeDraftStart && (rangeHoverDate = cell.dateStr)"
          @click="handleDayClick(cell)"
        >
          {{ cell.day }}
        </button>
      </div>

      <div class="mt-2.5 flex items-center justify-between border-t border-border-subtle pt-2 text-xs">
        <button
          type="button"
          class="font-medium text-brand hover:underline"
          @click="selectToday"
        >
          今天
        </button>
        <span v-if="mode === 'date-range' && rangeDraftStart" class="text-[11px] text-ink-muted">
          请选择结束日期
        </span>
        <button
          v-else-if="clearable"
          type="button"
          class="text-ink-muted hover:text-ink"
          @click="handleClear"
        >
          清空
        </button>
      </div>
    </div>

    <!-- Time Grid Popover -->
    <div
      v-if="open && mode === 'time'"
      class="absolute left-0 mt-1.5 w-[220px] max-h-60 overflow-y-auto rounded-card border border-border-default bg-surface p-2"
      :style="{ boxShadow: 'var(--shadow-popover)', zIndex: 'var(--z-popover)' }"
    >
      <div class="grid grid-cols-3 gap-1">
        <button
          v-for="t in timeOptions"
          :key="t"
          type="button"
          :class="[
            'h-8 rounded-control text-xs num-tabular transition-colors',
            modelValue === t
              ? 'bg-brand text-white font-semibold'
              : 'text-ink hover:bg-surface-hover',
          ]"
          @click="handleTimeClick(t)"
        >
          {{ t }}
        </button>
      </div>
    </div>

    <p v-if="error" class="mt-1 text-xs text-status-danger-text leading-snug">{{ error }}</p>
    <p v-else-if="hint" class="mt-1 text-[11px] text-ink-muted leading-snug">{{ hint }}</p>
  </div>
</template>

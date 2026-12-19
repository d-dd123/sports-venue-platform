<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import {
  CalendarClock,
  Check,
  Copy,
  Pencil,
  Plus,
  RefreshCw,
  RotateCcw,
  Trash2,
} from 'lucide-vue-next';
import { scheduleApi } from '@/api/schedule';
import {
  AppButton,
  AppConfirmModal,
  AppDataTable,
  AppDatePicker,
  AppEmptyState,
  AppErrorState,
  AppInlineAlert,
  AppInput,
  AppModal,
  AppSelect,
  AppSkeleton,
  StatusBadge,
  type DataTableColumn,
  type SelectOption,
} from '@/components/ui';
import { useAppToast, usePortalTheme } from '@/domain/portalTheme';
import { isApiRequestError } from '@/types/api';
import {
  HOURLY_CLOSE_OPTIONS,
  HOURLY_OPEN_OPTIONS,
  WEEKDAY_LABEL_MAP,
  calculateHourlySlots,
  type ScheduleRuleItem,
  type SpecialDateRuleItem,
} from '@/types/schedule';
import type { VenueSummary } from '@/types/venue';
import { getVenueNowParts } from '@/utils/venueBookingView';

interface EditableWeekdayRow {
  weekday: number;
  isOpen: boolean;
  openTime: string;
  closeTime: string;
}

const props = withDefaults(
  defineProps<{
    venue: VenueSummary;
    readonly?: boolean;
  }>(),
  {
    readonly: false,
  },
);

const emit = defineEmits<{
  (e: 'updated'): void;
}>();

const toast = useAppToast();
const injectedPortal = usePortalTheme();

const effectivePortal = computed(() =>
  injectedPortal.value === 'merchant' || injectedPortal.value === 'admin'
    ? injectedPortal.value
    : props.readonly
      ? 'admin'
      : 'merchant',
);

const isForcedOffline = computed(() => props.venue.venueStatus === 'FORCED_OFFLINE');
const canWrite = computed(() => !props.readonly && !isForcedOffline.value);

// Venue timezone today (Fixes D-04: never rely on browser local timezone)
const venueToday = computed(
  () => getVenueNowParts(props.venue.zoneId || 'Asia/Shanghai').dateStr,
);

// Weekly schedules state (Fixes D-07: explicit load error protection)
const loadingSchedules = ref(false);
const schedulesLoaded = ref(false);
const schedulesError = ref('');
const savingSchedules = ref(false);
const hasConfiguredWeekly = ref(false);
const weeklyRows = ref<EditableWeekdayRow[]>([]);
const savedSnapshot = ref('');

// Special dates state
const loadingSpecialDates = ref(false);
const specialDatesError = ref('');
const specialDates = ref<SpecialDateRuleItem[]>([]);

// Special date modal state
const specialModalOpen = ref(false);
const specialSubmitting = ref(false);
const specialEditingMode = ref(false);
const specialError = ref('');
const specialFieldErrors = reactive<{ businessDate: string; time: string; remark: string }>({
  businessDate: '',
  time: '',
  remark: '',
});
const specialForm = reactive<{
  businessDate: string;
  isOpen: boolean;
  openTime: string;
  closeTime: string;
  remark: string;
}>({
  businessDate: '',
  isOpen: false,
  openTime: '09:00',
  closeTime: '22:00',
  remark: '',
});

// Delete special date confirm modal
const deleteConfirmOpen = ref(false);
const pendingDeleteSpecial = ref<SpecialDateRuleItem | null>(null);
const deletingDate = ref<string | null>(null);

const openTimeOptions: SelectOption<string>[] = HOURLY_OPEN_OPTIONS.map((t) => ({
  label: t,
  value: t,
}));

const specialColumns = computed<DataTableColumn[]>(() => {
  const cols: DataTableColumn[] = [
    { key: 'businessDate', label: '适用日期', width: '190px', numeric: true },
    { key: 'status', label: '当天状态', width: '130px' },
    { key: 'hours', label: '营业时段', width: '175px', numeric: true },
    { key: 'remark', label: '备注说明', minWidth: '220px' },
  ];
  if (!props.readonly) {
    cols.push({ key: 'actions', label: '操作', width: '132px', align: 'right' });
  }
  return cols;
});

function createDefaultWeeklyRows(): EditableWeekdayRow[] {
  return Array.from({ length: 7 }, (_, index) => ({
    weekday: index + 1,
    isOpen: true,
    openTime: '09:00',
    closeTime: '22:00',
  }));
}

function serializeRows(rows: EditableWeekdayRow[]): string {
  return JSON.stringify(
    rows.map((r) => ({
      w: r.weekday,
      o: r.isOpen,
      s: r.isOpen ? r.openTime : '',
      e: r.isOpen ? r.closeTime : '',
    })),
  );
}

const hasUnsavedChanges = computed(
  () =>
    canWrite.value &&
    schedulesLoaded.value &&
    !schedulesError.value &&
    weeklyRows.value.length === 7 &&
    serializeRows(weeklyRows.value) !== savedSnapshot.value,
);

function getCloseOptions(openTime: string): SelectOption<string>[] {
  return HOURLY_CLOSE_OPTIONS.filter((t) => t > openTime).map((t) => ({
    label: t,
    value: t,
  }));
}

function handleRowOpenTimeChange(row: EditableWeekdayRow, nextOpen: string): void {
  row.openTime = nextOpen;
  if (row.closeTime <= row.openTime) {
    const nextClose = HOURLY_CLOSE_OPTIONS.find((t) => t > row.openTime);
    if (nextClose) {
      row.closeTime = nextClose;
    }
  }
}

function handleSpecialOpenTimeChange(nextOpen: string): void {
  specialForm.openTime = nextOpen;
  specialFieldErrors.time = '';
  if (specialForm.closeTime <= specialForm.openTime) {
    const nextClose = HOURLY_CLOSE_OPTIONS.find((t) => t > specialForm.openTime);
    if (nextClose) {
      specialForm.closeTime = nextClose;
    }
  }
}

function applyMondayToAll(): void {
  const monday = weeklyRows.value[0];
  if (!monday || !canWrite.value) return;
  weeklyRows.value = weeklyRows.value.map((row) => ({
    ...row,
    isOpen: monday.isOpen,
    openTime: monday.openTime,
    closeTime: monday.closeTime,
  }));
  toast.info('已将周一时段复制到全周，请点击「保存整周排期」生效');
}

function applyMondayToWeekdays(): void {
  const monday = weeklyRows.value[0];
  if (!monday || !canWrite.value) return;
  weeklyRows.value = weeklyRows.value.map((row) =>
    row.weekday <= 5
      ? {
          ...row,
          isOpen: monday.isOpen,
          openTime: monday.openTime,
          closeTime: monday.closeTime,
        }
      : row,
  );
  toast.info('已将周一时段复制到工作日（周一至周五）');
}

function applySaturdayToWeekend(): void {
  const saturday = weeklyRows.value[5];
  if (!saturday || !canWrite.value) return;
  weeklyRows.value = weeklyRows.value.map((row) =>
    row.weekday >= 6
      ? {
          ...row,
          isOpen: saturday.isOpen,
          openTime: saturday.openTime,
          closeTime: saturday.closeTime,
        }
      : row,
  );
  toast.info('已将周六时段同步至周日');
}

function discardChanges(): void {
  if (!savedSnapshot.value) return;
  try {
    const parsed = JSON.parse(savedSnapshot.value) as Array<{
      w: number;
      o: boolean;
      s: string;
      e: string;
    }>;
    weeklyRows.value = parsed.map((item) => ({
      weekday: item.w,
      isOpen: item.o,
      openTime: item.s || '09:00',
      closeTime: item.e || '22:00',
    }));
  } catch {
    void fetchSchedules();
  }
}

function parseHour(hhmm: string): number {
  const parsed = Number.parseInt(hhmm.slice(0, 2), 10);
  return Number.isFinite(parsed) ? parsed : 0;
}

function barStyle(row: EditableWeekdayRow): { left: string; width: string } {
  const start = Math.max(0, Math.min(23, parseHour(row.openTime)));
  const end = Math.max(start, Math.min(24, parseHour(row.closeTime)));
  return {
    left: `${(start / 24) * 100}%`,
    width: `${((end - start) / 24) * 100}%`,
  };
}

function formatDateWeekday(dateStr: string): string {
  const parts = dateStr.split('-').map((p) => Number.parseInt(p, 10));
  if (parts.length !== 3 || parts.some((n) => !Number.isFinite(n))) {
    return '';
  }
  const [y, m, d] = parts;
  const date = new Date(y!, m! - 1, d!);
  const jsDay = date.getDay();
  const isoWeekday = jsDay === 0 ? 7 : jsDay;
  return WEEKDAY_LABEL_MAP[isoWeekday] ?? '';
}

function mapServerSchedulesToRows(items: ScheduleRuleItem[]): EditableWeekdayRow[] {
  const byWeekday = new Map<number, ScheduleRuleItem>();
  for (const item of items) {
    byWeekday.set(item.weekday, item);
  }
  return Array.from({ length: 7 }, (_, index) => {
    const weekday = index + 1;
    const found = byWeekday.get(weekday);
    if (!found) {
      return { weekday, isOpen: true, openTime: '09:00', closeTime: '22:00' };
    }
    return {
      weekday,
      isOpen: found.isOpen,
      openTime: found.openTime || '09:00',
      closeTime: found.closeTime || '22:00',
    };
  });
}

async function fetchSchedules(): Promise<void> {
  loadingSchedules.value = true;
  schedulesError.value = '';
  try {
    const list = await scheduleApi.listVenueSchedules(props.venue.venueId);
    hasConfiguredWeekly.value = list.length === 7;
    const rows = list.length > 0 ? mapServerSchedulesToRows(list) : createDefaultWeeklyRows();
    weeklyRows.value = rows;
    savedSnapshot.value = serializeRows(rows);
    schedulesLoaded.value = true;
  } catch (error) {
    // D-07 fix: NEVER fall back to default 09:00-22:00 template on load error
    schedulesLoaded.value = false;
    weeklyRows.value = [];
    savedSnapshot.value = '';
    schedulesError.value = isApiRequestError(error)
      ? error.message
      : '无法加载常规营业排期，为防止误覆盖线上配置已禁用保存，请重试。';
  } finally {
    loadingSchedules.value = false;
  }
}

async function saveWeeklySchedules(): Promise<void> {
  if (!canWrite.value || savingSchedules.value || !schedulesLoaded.value || schedulesError.value) {
    return;
  }
  for (const row of weeklyRows.value) {
    if (row.isOpen && (!row.openTime || !row.closeTime || row.openTime >= row.closeTime)) {
      toast.warning(`${WEEKDAY_LABEL_MAP[row.weekday]} 的结束时间必须晚于开始时间`);
      return;
    }
  }

  savingSchedules.value = true;
  try {
    const saved = await scheduleApi.replaceVenueSchedules(props.venue.venueId, {
      items: weeklyRows.value.map((row) => ({
        weekday: row.weekday,
        isOpen: row.isOpen,
        openTime: row.isOpen ? row.openTime : undefined,
        closeTime: row.isOpen ? row.closeTime : undefined,
      })),
    });
    hasConfiguredWeekly.value = true;
    const rows = mapServerSchedulesToRows(saved);
    weeklyRows.value = rows;
    savedSnapshot.value = serializeRows(rows);
    toast.success('整周常规营业排期已保存');
    emit('updated');
  } catch (error) {
    toast.error(isApiRequestError(error) ? error.message : '保存常规营业排期失败');
  } finally {
    savingSchedules.value = false;
  }
}

async function fetchSpecialDates(): Promise<void> {
  loadingSpecialDates.value = true;
  specialDatesError.value = '';
  try {
    specialDates.value = await scheduleApi.listVenueSpecialDates(props.venue.venueId);
  } catch (error) {
    specialDatesError.value = isApiRequestError(error)
      ? error.message
      : '加载特殊日期规则失败，请重试';
  } finally {
    loadingSpecialDates.value = false;
  }
}

function clearSpecialErrors(): void {
  specialError.value = '';
  specialFieldErrors.businessDate = '';
  specialFieldErrors.time = '';
  specialFieldErrors.remark = '';
}

function openCreateSpecialModal(): void {
  if (!canWrite.value) return;
  clearSpecialErrors();
  specialEditingMode.value = false;
  specialForm.businessDate = '';
  specialForm.isOpen = false;
  specialForm.openTime = '09:00';
  specialForm.closeTime = '22:00';
  specialForm.remark = '';
  specialModalOpen.value = true;
}

function openEditSpecialModal(row: SpecialDateRuleItem): void {
  if (!canWrite.value) return;
  clearSpecialErrors();
  specialEditingMode.value = true;
  specialForm.businessDate = row.businessDate;
  specialForm.isOpen = row.isOpen;
  specialForm.openTime = row.openTime || '09:00';
  specialForm.closeTime = row.closeTime || '22:00';
  specialForm.remark = row.remark || '';
  specialModalOpen.value = true;
}

async function submitSpecialDate(): Promise<void> {
  if (specialSubmitting.value || !canWrite.value) return;
  clearSpecialErrors();

  if (!specialForm.businessDate) {
    specialFieldErrors.businessDate = '请选择适用日期';
    return;
  }
  if (!specialEditingMode.value && specialForm.businessDate < venueToday.value) {
    specialFieldErrors.businessDate = `日期不可早于场馆当前日期（${venueToday.value}）`;
    return;
  }
  if (
    specialForm.isOpen &&
    (!specialForm.openTime || !specialForm.closeTime || specialForm.openTime >= specialForm.closeTime)
  ) {
    specialFieldErrors.time = '营业结束时间必须晚于开始时间';
    return;
  }
  if (specialForm.remark.trim().length > 120) {
    specialFieldErrors.remark = '备注说明长度不能超过 120 个字符';
    return;
  }

  specialSubmitting.value = true;
  try {
    await scheduleApi.upsertSpecialDateRule(props.venue.venueId, specialForm.businessDate, {
      isOpen: specialForm.isOpen,
      openTime: specialForm.isOpen ? specialForm.openTime : undefined,
      closeTime: specialForm.isOpen ? specialForm.closeTime : undefined,
      remark: specialForm.remark.trim(),
    });
    toast.success('特殊日期规则已保存');
    specialModalOpen.value = false;
    await fetchSpecialDates();
    emit('updated');
  } catch (error) {
    specialError.value = isApiRequestError(error) ? error.message : '保存特殊日期规则失败';
  } finally {
    specialSubmitting.value = false;
  }
}

function requestDeleteSpecialDate(row: SpecialDateRuleItem): void {
  if (!canWrite.value) return;
  pendingDeleteSpecial.value = row;
  deleteConfirmOpen.value = true;
}

async function confirmDeleteSpecialDate(): Promise<void> {
  if (!canWrite.value || !pendingDeleteSpecial.value || deletingDate.value) return;
  const target = pendingDeleteSpecial.value;
  deletingDate.value = target.businessDate;
  try {
    await scheduleApi.deleteSpecialDateRule(props.venue.venueId, target.businessDate);
    deleteConfirmOpen.value = false;
    pendingDeleteSpecial.value = null;
    toast.success(`已删除 ${target.businessDate} 的特殊日期规则`);
    await fetchSpecialDates();
    emit('updated');
  } catch (error) {
    toast.error(isApiRequestError(error) ? error.message : '删除特殊日期规则失败');
  } finally {
    deletingDate.value = null;
  }
}

async function refreshAll(): Promise<void> {
  await Promise.all([fetchSchedules(), fetchSpecialDates()]);
}

watch(
  () => props.venue.venueId,
  () => {
    void refreshAll();
  },
);

onMounted(() => {
  void refreshAll();
});

defineExpose({
  hasUnsavedChanges,
  discardChanges,
});
</script>

<template>
  <div class="ui-v2 bg-transparent space-y-5" :data-portal="effectivePortal">
    <!-- Section 1: Weekly Recurring Schedule -->
    <section class="rounded-card border border-border-subtle bg-surface">
      <div
        class="flex items-center justify-between gap-4 border-b border-border-subtle px-5 py-4 rounded-t-card"
      >
        <div class="min-w-0">
          <div class="flex items-center gap-2">
            <h2 class="text-[15px] font-semibold text-ink">常规星期营业排期</h2>
            <span
              class="rounded-badge border border-border-subtle bg-surface-subtle px-2 py-0.5 text-[11px] text-ink-secondary font-mono-code"
            >
              {{ venue.zoneId }}
            </span>
            <StatusBadge
              v-if="hasUnsavedChanges"
              label="有未保存修改"
              tone="warning"
              compact
            />
          </div>
          <p class="mt-0.5 text-xs text-ink-muted">
            按整点小时配置周一至周日常规营业窗口（最晚至 23:00），支持一键同步工作日与全周
          </p>
        </div>

        <div class="flex items-center gap-2 shrink-0">
          <AppButton
            variant="ghost"
            size="sm"
            :loading="loadingSchedules"
            @click="fetchSchedules"
          >
            <template #icon>
              <RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
            </template>
            刷新
          </AppButton>

          <template v-if="!readonly">
            <AppButton
              v-if="hasUnsavedChanges"
              variant="ghost"
              size="sm"
              :disabled="savingSchedules"
              @click="discardChanges"
            >
              <template #icon>
                <RotateCcw class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
              </template>
              还原
            </AppButton>
            <AppButton
              variant="secondary"
              size="sm"
              :disabled="!canWrite || !schedulesLoaded || Boolean(schedulesError)"
              @click="applyMondayToWeekdays"
            >
              周一同步工作日
            </AppButton>
            <AppButton
              variant="secondary"
              size="sm"
              :disabled="!canWrite || !schedulesLoaded || Boolean(schedulesError)"
              @click="applySaturdayToWeekend"
            >
              周六同步周末
            </AppButton>
            <AppButton
              variant="secondary"
              size="sm"
              :disabled="!canWrite || !schedulesLoaded || Boolean(schedulesError)"
              @click="applyMondayToAll"
            >
              <template #icon>
                <Copy class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
              </template>
              周一同步全周
            </AppButton>
            <AppButton
              variant="primary"
              size="sm"
              :loading="savingSchedules"
              :disabled="!canWrite || !schedulesLoaded || Boolean(schedulesError)"
              @click="saveWeeklySchedules"
            >
              <template #icon>
                <Check class="h-3.5 w-3.5" :stroke-width="1.75" aria-hidden="true" />
              </template>
              保存整周排期
            </AppButton>
          </template>
        </div>
      </div>

      <!-- Load Error Gate (D-07 Protection) -->
      <div v-if="schedulesError" class="p-5">
        <AppErrorState
          title="加载常规营业排期失败"
          :description="schedulesError"
          @retry="fetchSchedules"
        />
      </div>

      <!-- Loading Skeleton -->
      <div v-else-if="loadingSchedules && !schedulesLoaded" class="p-5 space-y-2.5">
        <div
          v-for="idx in 7"
          :key="idx"
          class="flex items-center gap-4 rounded-control border border-border-subtle px-4 py-3"
        >
          <AppSkeleton width="56px" height="16px" />
          <AppSkeleton width="104px" height="28px" />
          <AppSkeleton width="220px" height="28px" />
          <AppSkeleton class="flex-1" height="12px" />
          <AppSkeleton width="64px" height="16px" />
        </div>
      </div>

      <!-- Weekly Schedule Table -->
      <template v-else>
        <div v-if="!hasConfiguredWeekly" class="px-5 pt-4">
          <AppInlineAlert
            tone="warning"
            compact
            :description="
              readonly
                ? '该场馆尚未保存常规营业排期（以下为系统默认参考预览，未实际入库）。'
                : '该场馆尚未保存常规营业排期，请确认下方各天营业时段后点击「保存整周排期」使其生效。'
            "
          />
        </div>

        <div class="divide-y divide-border-subtle">
          <div
            v-for="row in weeklyRows"
            :key="row.weekday"
            :class="[
              'grid grid-cols-[92px_132px_268px_minmax(180px,1fr)_88px] items-center gap-4 px-5 py-3 transition-colors',
              row.isOpen ? 'bg-surface hover:bg-surface-hover/50' : 'bg-surface-subtle/80',
            ]"
          >
            <!-- Weekday label -->
            <div class="flex items-center gap-2">
              <span class="text-[13px] font-semibold text-ink">
                {{ WEEKDAY_LABEL_MAP[row.weekday] }}
              </span>
              <span
                v-if="row.weekday >= 6"
                class="rounded px-1.5 py-0.5 text-[10px] font-medium bg-surface-muted text-ink-muted"
              >
                周末
              </span>
            </div>

            <!-- Open/Rest toggle -->
            <div>
              <div
                v-if="canWrite"
                class="inline-flex rounded-control border border-border-default bg-surface-subtle p-0.5"
                role="group"
                :aria-label="`${WEEKDAY_LABEL_MAP[row.weekday]}营业状态`"
              >
                <button
                  type="button"
                  :aria-pressed="row.isOpen"
                  :class="[
                    'h-6 rounded-[4px] px-2.5 text-xs font-medium transition-colors',
                    row.isOpen
                      ? 'bg-surface text-brand shadow-xs font-semibold'
                      : 'text-ink-muted hover:text-ink',
                  ]"
                  @click="row.isOpen = true"
                >
                  营业
                </button>
                <button
                  type="button"
                  :aria-pressed="!row.isOpen"
                  :class="[
                    'h-6 rounded-[4px] px-2.5 text-xs font-medium transition-colors',
                    !row.isOpen
                      ? 'bg-surface text-ink shadow-xs font-semibold'
                      : 'text-ink-muted hover:text-ink',
                  ]"
                  @click="row.isOpen = false"
                >
                  休息
                </button>
              </div>
              <StatusBadge
                v-else
                :label="row.isOpen ? '营业' : '休息'"
                :tone="row.isOpen ? 'success' : 'neutral'"
                compact
              />
            </div>

            <!-- Time range controls -->
            <div class="flex items-center gap-2">
              <template v-if="row.isOpen">
                <template v-if="canWrite">
                  <div class="w-[108px]">
                    <AppSelect
                      :model-value="row.openTime"
                      :options="openTimeOptions"
                      size="sm"
                      @update:model-value="(val) => handleRowOpenTimeChange(row, String(val))"
                    />
                  </div>
                  <span class="text-xs text-ink-muted">至</span>
                  <div class="w-[108px]">
                    <AppSelect
                      :model-value="row.closeTime"
                      :options="getCloseOptions(row.openTime)"
                      size="sm"
                      @update:model-value="(val) => { row.closeTime = String(val); }"
                    />
                  </div>
                </template>
                <span v-else class="text-[13px] font-medium text-ink num-tabular">
                  {{ row.openTime }} – {{ row.closeTime }}
                </span>
              </template>
              <span v-else class="text-xs text-ink-muted">当日休息，不开放预约</span>
            </div>

            <!-- 24h mini visual timeline strip -->
            <div class="flex flex-col gap-1">
              <div
                class="relative h-3 w-full rounded-full bg-surface-muted overflow-hidden border border-border-subtle"
              >
                <div
                  v-if="row.isOpen"
                  class="absolute top-0 bottom-0 rounded-full bg-brand-soft border border-brand-border"
                  :style="barStyle(row)"
                />
              </div>
              <div
                v-if="row.weekday === 1"
                class="flex justify-between text-[10px] text-ink-disabled num-tabular leading-none"
              >
                <span>00:00</span>
                <span>06:00</span>
                <span>12:00</span>
                <span>18:00</span>
                <span>24:00</span>
              </div>
            </div>

            <!-- Hourly slot count -->
            <div class="text-right">
              <span
                v-if="row.isOpen"
                class="inline-flex items-center rounded-badge bg-surface-muted px-2 py-0.5 text-xs font-medium text-ink-secondary num-tabular"
              >
                {{ calculateHourlySlots(row.openTime, row.closeTime) }} 时段
              </span>
              <span v-else class="text-xs text-ink-disabled">—</span>
            </div>
          </div>
        </div>
      </template>
    </section>

    <!-- Section 2: Special Date Overrides -->
    <section class="rounded-card border border-border-subtle bg-surface overflow-hidden">
      <div
        class="flex items-center justify-between gap-4 border-b border-border-subtle px-5 py-4"
      >
        <div class="min-w-0">
          <h2 class="text-[15px] font-semibold text-ink">特殊日期覆盖规则</h2>
          <p class="mt-0.5 text-xs text-ink-muted">
            针对节假日延长营业或临时闭馆单独生效，优先级高于常规星期排期（按场馆时区 {{ venue.zoneId }} 校验日期）
          </p>
        </div>

        <div class="flex items-center gap-2 shrink-0">
          <AppButton
            variant="ghost"
            size="sm"
            :loading="loadingSpecialDates"
            @click="fetchSpecialDates"
          >
            <template #icon>
              <RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
            </template>
            刷新
          </AppButton>
          <AppButton
            v-if="!readonly"
            variant="primary"
            size="sm"
            :disabled="!canWrite"
            @click="openCreateSpecialModal"
          >
            <template #icon>
              <Plus class="h-3.5 w-3.5" :stroke-width="1.75" aria-hidden="true" />
            </template>
            新增特殊日期
          </AppButton>
        </div>
      </div>

      <div class="p-0">
        <AppDataTable
          :columns="specialColumns"
          :rows="specialDates"
          :loading="loadingSpecialDates"
          :error="specialDatesError"
          row-key="specialRuleId"
          min-table-width="720px"
          @retry="fetchSpecialDates"
        >
          <template #cell-businessDate="{ row }">
            <div class="flex items-center gap-2">
              <span class="font-medium text-ink num-tabular">
                {{ (row as SpecialDateRuleItem).businessDate }}
              </span>
              <span class="rounded bg-surface-muted px-1.5 py-0.5 text-[11px] text-ink-muted">
                {{ formatDateWeekday((row as SpecialDateRuleItem).businessDate) }}
              </span>
            </div>
          </template>

          <template #cell-status="{ row }">
            <StatusBadge
              :label="(row as SpecialDateRuleItem).isOpen ? '特殊营业' : '临时闭馆'"
              :tone="(row as SpecialDateRuleItem).isOpen ? 'success' : 'danger'"
              compact
            />
          </template>

          <template #cell-hours="{ row }">
            <span
              v-if="(row as SpecialDateRuleItem).isOpen"
              class="text-ink num-tabular font-medium"
            >
              {{ (row as SpecialDateRuleItem).openTime }} – {{ (row as SpecialDateRuleItem).closeTime }}
              <span class="ml-1 text-xs font-normal text-ink-muted">
                ({{
                  calculateHourlySlots(
                    (row as SpecialDateRuleItem).openTime,
                    (row as SpecialDateRuleItem).closeTime,
                  )
                }}h)
              </span>
            </span>
            <span v-else class="text-xs text-ink-muted">全天闭馆</span>
          </template>

          <template #cell-remark="{ row }">
            <span class="text-ink-secondary">
              {{ (row as SpecialDateRuleItem).remark || '—' }}
            </span>
          </template>

          <template #cell-actions="{ row }">
            <div class="flex items-center justify-end gap-1">
              <AppButton
                variant="ghost"
                size="sm"
                :disabled="!canWrite"
                @click="openEditSpecialModal(row as SpecialDateRuleItem)"
              >
                <template #icon>
                  <Pencil class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
                </template>
                编辑
              </AppButton>
              <AppButton
                variant="ghost"
                size="sm"
                :disabled="!canWrite"
                :loading="deletingDate === (row as SpecialDateRuleItem).businessDate"
                @click="requestDeleteSpecialDate(row as SpecialDateRuleItem)"
              >
                <template #icon>
                  <Trash2
                    class="h-3.5 w-3.5 text-status-danger-text"
                    :stroke-width="1.5"
                    aria-hidden="true"
                  />
                </template>
                <span class="text-status-danger-text">删除</span>
              </AppButton>
            </div>
          </template>

          <template #empty>
            <AppEmptyState
              title="暂未设置特殊日期规则"
              description="常规营业按上方周一至周日排期执行；遇到节假日调休或检修闭馆时可在此添加单日覆盖。"
              compact
            >
              <template #icon>
                <CalendarClock class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
              </template>
              <template v-if="!readonly && canWrite" #actions>
                <AppButton variant="secondary" size="sm" @click="openCreateSpecialModal">
                  新增特殊日期规则
                </AppButton>
              </template>
            </AppEmptyState>
          </template>
        </AppDataTable>
      </div>
    </section>

    <!-- Create / Edit Special Date Modal -->
    <AppModal
      v-model:open="specialModalOpen"
      :title="specialEditingMode ? '编辑特殊日期规则' : '新增特殊日期规则'"
      :subtitle="`场馆时区：${venue.zoneId}（今日：${venueToday}）`"
      width="sm"
      :busy="specialSubmitting"
    >
      <form id="special-date-form" class="space-y-4" novalidate @submit.prevent="submitSpecialDate">
        <AppInlineAlert v-if="specialError" tone="danger" compact :description="specialError" />

        <AppDatePicker
          id="sd-business-date"
          :model-value="specialForm.businessDate"
          label="适用日期"
          placeholder="请选择覆盖日期"
          :min="specialEditingMode ? undefined : venueToday"
          :disabled="specialEditingMode"
          :error="specialFieldErrors.businessDate"
          required
          @update:model-value="(val) => {
            specialForm.businessDate = String(val || '');
            specialFieldErrors.businessDate = '';
          }"
        />

        <div>
          <span class="mb-1.5 block text-xs font-medium text-ink">
            当天营业状态 <span class="text-status-danger-text">*</span>
          </span>
          <div class="grid grid-cols-2 gap-2">
            <button
              type="button"
              :aria-pressed="!specialForm.isOpen"
              :class="[
                'h-9 rounded-control border text-xs font-medium transition-colors',
                !specialForm.isOpen
                  ? 'border-status-danger-border bg-status-danger-bg text-status-danger-text font-semibold'
                  : 'border-border-default bg-surface text-ink-secondary hover:bg-surface-hover',
              ]"
              @click="specialForm.isOpen = false; specialFieldErrors.time = ''"
            >
              临时闭馆（全天不可约）
            </button>
            <button
              type="button"
              :aria-pressed="specialForm.isOpen"
              :class="[
                'h-9 rounded-control border text-xs font-medium transition-colors',
                specialForm.isOpen
                  ? 'border-brand bg-brand-soft text-brand font-semibold'
                  : 'border-border-default bg-surface text-ink-secondary hover:bg-surface-hover',
              ]"
              @click="specialForm.isOpen = true"
            >
              特殊营业（自定义整点）
            </button>
          </div>
        </div>

        <div v-if="specialForm.isOpen" class="space-y-2">
          <div class="grid grid-cols-2 gap-3">
            <AppSelect
              id="sd-open-time"
              :model-value="specialForm.openTime"
              label="开始时间（整点）"
              :options="openTimeOptions"
              required
              @update:model-value="(val) => handleSpecialOpenTimeChange(String(val))"
            />
            <AppSelect
              id="sd-close-time"
              :model-value="specialForm.closeTime"
              label="结束时间（整点）"
              :options="getCloseOptions(specialForm.openTime)"
              required
              @update:model-value="(val) => {
                specialForm.closeTime = String(val);
                specialFieldErrors.time = '';
              }"
            />
          </div>
          <p v-if="specialFieldErrors.time" class="text-xs text-status-danger-text">
            {{ specialFieldErrors.time }}
          </p>
        </div>

        <AppInput
          id="sd-remark"
          v-model="specialForm.remark"
          label="备注说明（选填）"
          placeholder="例如：春节假期闭馆、国庆节延长营业至 23:00"
          :maxlength="120"
          :error="specialFieldErrors.remark"
          @update:model-value="specialFieldErrors.remark = ''"
        />
      </form>

      <template #footer>
        <AppButton variant="ghost" :disabled="specialSubmitting" @click="specialModalOpen = false">
          取消
        </AppButton>
        <AppButton
          type="submit"
          form="special-date-form"
          variant="primary"
          :loading="specialSubmitting"
        >
          保存规则
        </AppButton>
      </template>
    </AppModal>

    <!-- Delete Special Date Confirm Modal -->
    <AppConfirmModal
      v-model:open="deleteConfirmOpen"
      title="确认删除特殊日期规则"
      :subtitle="pendingDeleteSpecial?.businessDate"
      :description="
        pendingDeleteSpecial
          ? `确定删除 ${pendingDeleteSpecial.businessDate} 的特殊日期覆盖规则吗？`
          : ''
      "
      impact-warning="删除后该日期将自动恢复按常规星期排期执行，不影响已确认的历史预约。"
      tone="danger"
      confirm-text="确认删除"
      :busy="Boolean(deletingDate)"
      @confirm="confirmDeleteSpecialDate"
    />
  </div>
</template>

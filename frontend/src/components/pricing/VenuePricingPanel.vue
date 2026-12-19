<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import {
  AlertTriangle,
  CalendarDays,
  Grid2x2,
  Layers,
  List,
  Pencil,
  Plus,
  RefreshCw,
  Search,
  Trash2,
} from 'lucide-vue-next';
import { pricingApi } from '@/api/pricing';
import { scheduleApi } from '@/api/schedule';
import PriceRuleEditorDialog from '@/components/pricing/PriceRuleEditorDialog.vue';
import {
  AppButton,
  AppConfirmModal,
  AppDataTable,
  AppEmptyState,
  AppErrorState,
  AppInlineAlert,
  AppSkeleton,
  StatusBadge,
  type DataTableColumn,
} from '@/components/ui';
import { useAppToast, usePortalTheme } from '@/domain/portalTheme';
import { isApiRequestError } from '@/types/api';
import { formatCourtDisplayName, type CourtSummary } from '@/types/court';
import {
  formatBusinessDateWeekday,
  formatPriceAmount,
  formatPriceRange,
  summarizePriceRules,
  type CalendarScope,
  type PriceRuleEditorTarget,
  type PriceRuleItem,
  type PriceRuleSummary,
} from '@/types/pricing';
import {
  WEEKDAY_LABEL_MAP,
  calculateHourlySlots,
  type ScheduleRuleItem,
} from '@/types/schedule';
import { SPORT_TYPE_LABEL_MAP, type SportType, type VenueSummary } from '@/types/venue';
import { formatCurrencyCompact } from '@/utils/formatters';

interface SelectedTarget {
  priceScope: 'SPORT_TYPE' | 'COURT';
  sportType: SportType;
  courtId?: string;
}

interface TimelineSegment {
  key: string;
  type: 'configured' | 'inherited' | 'gap' | 'rest';
  startHour: number;
  endHour: number;
  rule?: PriceRuleItem;
}

interface WeekdayMatrixRow {
  weekday: number;
  label: string;
  isOpen: boolean;
  openHour: number | null;
  closeHour: number | null;
  openTimeText: string;
  segments: TimelineSegment[];
  gapHours: number;
}

const props = withDefaults(
  defineProps<{
    venue: VenueSummary;
    courts: CourtSummary[];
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

// Data state
const loading = ref(false);
const rulesError = ref('');
const allRules = ref<PriceRuleItem[]>([]);
const weeklySchedules = ref<ScheduleRuleItem[]>([]);

// Left tree selection & court filter
const selectedTarget = ref<SelectedTarget | null>(null);
const courtKeyword = ref('');
const courtSportFilter = ref<SportType | 'ALL'>('ALL');

// Right canvas controls
const calendarMode = ref<CalendarScope>('WEEKLY');
const weeklyDisplayMode = ref<'matrix' | 'list'>('matrix');
const axisRangeMode = ref<'smart' | 'full'>('smart');

// Readonly / click inspection banner
const inspectedInfo = ref<{
  title: string;
  detail: string;
  tone: 'info' | 'warning' | 'neutral';
} | null>(null);

// Editor drawer state
const editorVisible = ref(false);
const editingRule = ref<PriceRuleItem | null>(null);
const initialCalendarScope = ref<CalendarScope>('WEEKLY');
const initialWeekday = ref<number>(1);
const initialStartTime = ref<string>('08:00');
const initialEndTime = ref<string>('22:00');

// Delete confirm modal state
const deleteConfirmOpen = ref(false);
const pendingDeleteRule = ref<PriceRuleItem | null>(null);
const deletingId = ref<string | null>(null);

const ALL_WEEKDAYS = [1, 2, 3, 4, 5, 6, 7];

function parseHour(hhmm?: string | null): number | null {
  if (!hhmm || hhmm.length < 2) return null;
  const h = Number.parseInt(hhmm.slice(0, 2), 10);
  return Number.isFinite(h) ? h : null;
}

function formatHour(hour: number): string {
  return `${String(hour).padStart(2, '0')}:00`;
}

const scheduleByWeekday = computed(() => {
  const map = new Map<number, ScheduleRuleItem>();
  for (const item of weeklySchedules.value) {
    map.set(item.weekday, item);
  }
  return map;
});

const hasWeeklySchedules = computed(() => weeklySchedules.value.length > 0);

function countUnpricedHoursForSport(sportType: SportType): number {
  if (!hasWeeklySchedules.value) return 0;
  const sportWeekly = allRules.value.filter(
    (r) => r.priceScope === 'SPORT_TYPE' && r.sportType === sportType && r.calendarScope === 'WEEKLY',
  );
  let missing = 0;
  for (const day of ALL_WEEKDAYS) {
    const sched = scheduleByWeekday.value.get(day);
    if (!sched || !sched.isOpen) continue;
    const openH = parseHour(sched.openTime);
    const closeH = parseHour(sched.closeTime);
    if (openH === null || closeH === null || closeH <= openH) continue;
    const dayRules = sportWeekly.filter((r) => r.weekday === day);
    for (let h = openH; h < closeH; h += 1) {
      const covered = dayRules.some((r) => {
        const s = parseHour(r.startTime);
        const e = parseHour(r.endTime);
        return s !== null && e !== null && h >= s && h < e;
      });
      if (!covered) missing += 1;
    }
  }
  return missing;
}

// Left Tree Data
const sportTreeItems = computed(() =>
  props.venue.sportTypes.map((sportType) => {
    const rules = allRules.value.filter(
      (r) => r.priceScope === 'SPORT_TYPE' && r.sportType === sportType,
    );
    return {
      sportType,
      label: SPORT_TYPE_LABEL_MAP[sportType] ?? sportType,
      rules,
      summary: summarizePriceRules(rules),
      gapHours: countUnpricedHoursForSport(sportType),
      courtCount: props.courts.filter((c) => c.sportType === sportType).length,
    };
  }),
);

const sportSummaryMap = computed(() => {
  const map = new Map<SportType, PriceRuleSummary>();
  for (const item of sportTreeItems.value) {
    map.set(item.sportType, item.summary);
  }
  return map;
});

const courtTreeItems = computed(() =>
  props.courts.map((court) => {
    const rules = allRules.value.filter(
      (r) => r.priceScope === 'COURT' && r.courtId === court.courtId,
    );
    return {
      court,
      displayName: formatCourtDisplayName(court.sportType, court.courtCode),
      sportLabel: SPORT_TYPE_LABEL_MAP[court.sportType] ?? court.sportType,
      rules,
      summary: summarizePriceRules(rules),
      parentSportSummary: sportSummaryMap.value.get(court.sportType) ?? summarizePriceRules([]),
    };
  }),
);

const filteredCourtTreeItems = computed(() => {
  const q = courtKeyword.value.trim().toLowerCase();
  return courtTreeItems.value.filter((item) => {
    if (courtSportFilter.value !== 'ALL' && item.court.sportType !== courtSportFilter.value) {
      return false;
    }
    if (!q) return true;
    return (
      item.displayName.toLowerCase().includes(q) ||
      item.court.courtCode.toLowerCase().includes(q) ||
      item.sportLabel.toLowerCase().includes(q)
    );
  });
});

// Ensure a valid default selection whenever venue/courts change
function ensureValidSelection(): void {
  const current = selectedTarget.value;
  if (current) {
    if (
      current.priceScope === 'SPORT_TYPE' &&
      props.venue.sportTypes.includes(current.sportType)
    ) {
      return;
    }
    if (
      current.priceScope === 'COURT' &&
      current.courtId &&
      props.courts.some((c) => c.courtId === current.courtId)
    ) {
      return;
    }
  }
  const firstSport = props.venue.sportTypes[0];
  if (firstSport) {
    selectedTarget.value = { priceScope: 'SPORT_TYPE', sportType: firstSport };
  } else {
    selectedTarget.value = null;
  }
}

const activeSportItem = computed(() => {
  if (!selectedTarget.value || selectedTarget.value.priceScope !== 'SPORT_TYPE') return null;
  return (
    sportTreeItems.value.find((item) => item.sportType === selectedTarget.value?.sportType) ?? null
  );
});

const activeCourtItem = computed(() => {
  if (!selectedTarget.value || selectedTarget.value.priceScope !== 'COURT') return null;
  return (
    courtTreeItems.value.find((item) => item.court.courtId === selectedTarget.value?.courtId) ??
    null
  );
});

const activeTargetRules = computed<PriceRuleItem[]>(() => {
  if (activeSportItem.value) return activeSportItem.value.rules;
  if (activeCourtItem.value) return activeCourtItem.value.rules;
  return [];
});

const activeWeeklyRules = computed<PriceRuleItem[]>(() =>
  activeTargetRules.value
    .filter((r) => r.calendarScope === 'WEEKLY')
    .sort((a, b) => (a.weekday ?? 0) - (b.weekday ?? 0) || a.startTime.localeCompare(b.startTime)),
);

const activeSpecialRules = computed<PriceRuleItem[]>(() =>
  activeTargetRules.value
    .filter((r) => r.calendarScope === 'SPECIAL_DATE')
    .sort(
      (a, b) =>
        (a.businessDate || '').localeCompare(b.businessDate || '') ||
        a.startTime.localeCompare(b.startTime),
    ),
);

const parentSportWeeklyRules = computed<PriceRuleItem[]>(() => {
  if (!activeCourtItem.value) return [];
  const sport = activeCourtItem.value.court.sportType;
  return allRules.value.filter(
    (r) => r.priceScope === 'SPORT_TYPE' && r.sportType === sport && r.calendarScope === 'WEEKLY',
  );
});

const parentSportSpecialCount = computed(() => {
  if (!activeCourtItem.value) return 0;
  const sport = activeCourtItem.value.court.sportType;
  return allRules.value.filter(
    (r) =>
      r.priceScope === 'SPORT_TYPE' && r.sportType === sport && r.calendarScope === 'SPECIAL_DATE',
  ).length;
});

const editorTarget = computed<PriceRuleEditorTarget | null>(() => {
  if (activeSportItem.value) {
    return {
      priceScope: 'SPORT_TYPE',
      sportType: activeSportItem.value.sportType,
      title: `${activeSportItem.value.label} · 项目默认价`,
      subtitle: '适用于该运动项目下未单独设专属价的所有场地',
    };
  }
  if (activeCourtItem.value) {
    return {
      priceScope: 'COURT',
      courtId: activeCourtItem.value.court.courtId,
      sportType: activeCourtItem.value.court.sportType,
      title: `${activeCourtItem.value.displayName} · 场地专属价`,
      subtitle: `所属项目：${activeCourtItem.value.sportLabel}；仅覆盖设定时段，其余时段沿用项目默认价`,
    };
  }
  return null;
});

// Axis range calculation for 7×24 Visual Matrix
const axisBounds = computed<{ start: number; end: number }>(() => {
  if (axisRangeMode.value === 'full') {
    return { start: 0, end: 23 };
  }
  let minH = 23;
  let maxH = 0;
  let foundAny = false;

  for (const sched of weeklySchedules.value) {
    if (!sched.isOpen) continue;
    const s = parseHour(sched.openTime);
    const e = parseHour(sched.closeTime);
    if (s !== null && e !== null && e > s) {
      minH = Math.min(minH, s);
      maxH = Math.max(maxH, e);
      foundAny = true;
    }
  }
  for (const rule of [...activeWeeklyRules.value, ...parentSportWeeklyRules.value]) {
    const s = parseHour(rule.startTime);
    const e = parseHour(rule.endTime);
    if (s !== null && e !== null && e > s) {
      minH = Math.min(minH, s);
      maxH = Math.max(maxH, e);
      foundAny = true;
    }
  }

  if (!foundAny) {
    return { start: 8, end: 23 };
  }
  // Ensure at least a readable 10-hour span while strictly enclosing all rules & open windows
  let start = Math.max(0, minH);
  let end = Math.min(23, maxH);
  if (end - start < 10) {
    const deficit = 10 - (end - start);
    start = Math.max(0, start - Math.floor(deficit / 2));
    end = Math.min(23, start + 10);
  }
  return { start, end };
});

const axisHours = computed<number[]>(() => {
  const { start, end } = axisBounds.value;
  const list: number[] = [];
  for (let h = start; h <= end; h += 1) {
    list.push(h);
  }
  return list;
});

const axisSpan = computed(() => Math.max(1, axisBounds.value.end - axisBounds.value.start));

const matrixRows = computed<WeekdayMatrixRow[]>(() => {
  const { start: axisStart, end: axisEnd } = axisBounds.value;
  const isCourtMode = Boolean(activeCourtItem.value);

  return ALL_WEEKDAYS.map((weekday) => {
    const sched = scheduleByWeekday.value.get(weekday);
    const isOpen = sched ? sched.isOpen : true;
    const openH = sched && sched.isOpen ? parseHour(sched.openTime) : null;
    const closeH = sched && sched.isOpen ? parseHour(sched.closeTime) : null;

    const explicitDayRules = activeWeeklyRules.value.filter((r) => r.weekday === weekday);
    const inheritedDayRules = isCourtMode
      ? parentSportWeeklyRules.value.filter((r) => r.weekday === weekday)
      : [];

    const segments: TimelineSegment[] = [];
    let gapHours = 0;

    for (let h = axisStart; h < axisEnd; h += 1) {
      const explicitRule = explicitDayRules.find((r) => {
        const s = parseHour(r.startTime);
        const e = parseHour(r.endTime);
        return s !== null && e !== null && h >= s && h < e;
      });
      const inheritedRule = !explicitRule
        ? inheritedDayRules.find((r) => {
            const s = parseHour(r.startTime);
            const e = parseHour(r.endTime);
            return s !== null && e !== null && h >= s && h < e;
          })
        : undefined;

      const withinOperating =
        hasWeeklySchedules.value &&
        isOpen &&
        openH !== null &&
        closeH !== null &&
        h >= openH &&
        h < closeH;

      let type: TimelineSegment['type'];
      let rule: PriceRuleItem | undefined;

      if (explicitRule) {
        type = 'configured';
        rule = explicitRule;
      } else if (inheritedRule && (!hasWeeklySchedules.value || withinOperating)) {
        type = 'inherited';
        rule = inheritedRule;
      } else if (withinOperating) {
        type = 'gap';
        gapHours += 1;
      } else {
        type = 'rest';
      }

      const prev = segments[segments.length - 1];
      if (
        prev &&
        prev.type === type &&
        prev.rule?.priceRuleId === rule?.priceRuleId &&
        prev.endHour === h
      ) {
        prev.endHour = h + 1;
      } else {
        segments.push({
          key: `${weekday}-${type}-${rule?.priceRuleId ?? 'none'}-${h}`,
          type,
          startHour: h,
          endHour: h + 1,
          rule,
        });
      }
    }

    const openTimeText = !hasWeeklySchedules.value
      ? '未配排期'
      : isOpen && sched?.openTime && sched?.closeTime
        ? `${sched.openTime.slice(0, 2)}–${sched.closeTime.slice(0, 2)}`
        : '休息';

    return {
      weekday,
      label: WEEKDAY_LABEL_MAP[weekday] ?? `周${weekday}`,
      isOpen,
      openHour: openH,
      closeHour: closeH,
      openTimeText,
      segments,
      gapHours,
    };
  });
});

const totalActiveGapHours = computed(() =>
  matrixRows.value.reduce((acc, row) => acc + row.gapHours, 0),
);

function segmentPositionStyle(seg: TimelineSegment): { left: string; width: string } {
  const { start } = axisBounds.value;
  const leftPct = ((seg.startHour - start) / axisSpan.value) * 100;
  const widthPct = ((seg.endHour - seg.startHour) / axisSpan.value) * 100;
  return {
    left: `${leftPct}%`,
    width: `${widthPct}%`,
  };
}

// Table columns for List View & Special Date View
const weeklyListColumns = computed<DataTableColumn[]>(() => {
  const cols: DataTableColumn[] = [
    { key: 'weekday', label: '适用星期', width: '120px' },
    { key: 'timeRange', label: '价格时段', width: '170px', numeric: true },
    { key: 'slots', label: '包含时段', width: '110px', numeric: true },
    { key: 'amount', label: '每 60 分钟单价', width: '160px', align: 'right', numeric: true },
  ];
  if (!props.readonly) {
    cols.push({ key: 'actions', label: '操作', width: '132px', align: 'right' });
  }
  return cols;
});

const specialColumns = computed<DataTableColumn[]>(() => {
  const cols: DataTableColumn[] = [
    { key: 'businessDate', label: '适用日期', width: '190px', numeric: true },
    { key: 'timeRange', label: '价格时段', width: '170px', numeric: true },
    { key: 'slots', label: '包含时段', width: '110px', numeric: true },
    { key: 'amount', label: '每 60 分钟单价', width: '160px', align: 'right', numeric: true },
  ];
  if (!props.readonly) {
    cols.push({ key: 'actions', label: '操作', width: '132px', align: 'right' });
  }
  return cols;
});

// Selection handlers
function selectSport(sportType: SportType): void {
  selectedTarget.value = { priceScope: 'SPORT_TYPE', sportType };
  inspectedInfo.value = null;
}

function selectCourt(court: CourtSummary): void {
  selectedTarget.value = {
    priceScope: 'COURT',
    sportType: court.sportType,
    courtId: court.courtId,
  };
  inspectedInfo.value = null;
}

// Drawer openers
function openCreateDrawer(options?: {
  calendarScope?: CalendarScope;
  weekday?: number;
  startTime?: string;
  endTime?: string;
}): void {
  if (!canWrite.value || !editorTarget.value) return;
  editingRule.value = null;
  initialCalendarScope.value = options?.calendarScope ?? calendarMode.value;
  initialWeekday.value =
    options?.weekday && options.weekday >= 1 && options.weekday <= 7 ? options.weekday : 1;
  initialStartTime.value = options?.startTime || '08:00';
  initialEndTime.value = options?.endTime || '22:00';
  editorVisible.value = true;
}

function openEditDrawer(rule: PriceRuleItem): void {
  if (!canWrite.value || !editorTarget.value) return;
  editingRule.value = rule;
  initialCalendarScope.value = rule.calendarScope;
  initialWeekday.value = rule.weekday ?? 1;
  initialStartTime.value = rule.startTime;
  initialEndTime.value = rule.endTime;
  editorVisible.value = true;
}

function handleSegmentClick(row: WeekdayMatrixRow, seg: TimelineSegment): void {
  const rangeStr = `${formatHour(seg.startHour)}–${formatHour(seg.endHour)}`;

  if (seg.type === 'configured' && seg.rule) {
    if (canWrite.value) {
      openEditDrawer(seg.rule);
    } else {
      inspectedInfo.value = {
        title: `${row.label} ${seg.rule.startTime}–${seg.rule.endTime} · ${formatPriceAmount(seg.rule.amount)} / 时`,
        detail: `${
          seg.rule.priceScope === 'COURT' ? '场地专属价' : '项目默认价'
        }（共 ${calculateHourlySlots(seg.rule.startTime, seg.rule.endTime)} 个预约时段，当前为只读查阅模式）`,
        tone: 'info',
      };
    }
    return;
  }

  if (seg.type === 'inherited' && seg.rule) {
    if (canWrite.value) {
      openCreateDrawer({
        calendarScope: 'WEEKLY',
        weekday: row.weekday,
        startTime: formatHour(seg.startHour),
        endTime: formatHour(seg.endHour),
      });
    } else {
      inspectedInfo.value = {
        title: `${row.label} ${rangeStr} · 沿用项目默认价 ${formatPriceAmount(seg.rule.amount)} / 时`,
        detail: '该场地在此区间未设专属价，自动继承所属运动项目默认价格。',
        tone: 'neutral',
      };
    }
    return;
  }

  if (seg.type === 'gap') {
    if (canWrite.value) {
      openCreateDrawer({
        calendarScope: 'WEEKLY',
        weekday: row.weekday,
        startTime: formatHour(seg.startHour),
        endTime: formatHour(seg.endHour),
      });
    } else {
      inspectedInfo.value = {
        title: `${row.label} ${rangeStr} · 营业时段未定价`,
        detail: '该区间处于常规营业时间内但尚未配置任何有效价格，消费端将不可预约此区间。',
        tone: 'warning',
      };
    }
  }
}

// Delete workflow
function requestDeleteRule(rule: PriceRuleItem): void {
  if (!canWrite.value) return;
  pendingDeleteRule.value = rule;
  deleteConfirmOpen.value = true;
}

function formatRuleDeleteSummary(rule: PriceRuleItem): string {
  const scopeLabel =
    rule.calendarScope === 'WEEKLY'
      ? `每${WEEKDAY_LABEL_MAP[rule.weekday ?? 1] ?? ''}`
      : `${rule.businessDate || ''}（特殊日期）`;
  return `${scopeLabel} ${rule.startTime}–${rule.endTime}（${formatPriceAmount(rule.amount)}/时）`;
}

async function confirmDeleteRule(): Promise<void> {
  if (!canWrite.value || !pendingDeleteRule.value || deletingId.value) return;
  const targetRule = pendingDeleteRule.value;
  deletingId.value = targetRule.priceRuleId;
  try {
    await pricingApi.deletePriceRule(props.venue.venueId, targetRule.priceRuleId);
    deleteConfirmOpen.value = false;
    pendingDeleteRule.value = null;
    toast.success('价格规则已删除');
    await fetchData();
    emit('updated');
  } catch (error) {
    toast.error(isApiRequestError(error) ? error.message : '删除价格规则失败');
  } finally {
    deletingId.value = null;
  }
}

async function handleRuleSaved(): Promise<void> {
  await fetchData();
  emit('updated');
}

async function fetchData(): Promise<void> {
  loading.value = true;
  rulesError.value = '';
  try {
    const [rulesRes, schedRes] = await Promise.allSettled([
      pricingApi.listVenuePriceRules(props.venue.venueId),
      scheduleApi.listVenueSchedules(props.venue.venueId),
    ]);

    if (rulesRes.status === 'fulfilled') {
      allRules.value = rulesRes.value;
    } else {
      const err = rulesRes.reason;
      rulesError.value = isApiRequestError(err) ? err.message : '加载价格规则失败，请重试';
    }

    if (schedRes.status === 'fulfilled') {
      weeklySchedules.value = schedRes.value;
    }
  } finally {
    loading.value = false;
  }
}

watch(
  () => props.venue.venueId,
  () => {
    courtKeyword.value = '';
    courtSportFilter.value = 'ALL';
    inspectedInfo.value = null;
    ensureValidSelection();
    void fetchData();
  },
);

watch(
  () => [props.venue.sportTypes, props.courts] as const,
  () => {
    ensureValidSelection();
  },
  { deep: true },
);

onMounted(() => {
  ensureValidSelection();
  void fetchData();
});
</script>

<template>
  <div class="ui-v2 bg-transparent space-y-4" :data-portal="effectivePortal">
    <!-- Load Error Gate -->
    <div
      v-if="rulesError"
      class="rounded-card border border-border-subtle bg-surface p-6"
    >
      <AppErrorState
        title="加载价格规则失败"
        :description="rulesError"
        @retry="fetchData"
      />
    </div>

    <!-- Empty venue with no sports configured -->
    <div
      v-else-if="sportTreeItems.length === 0"
      class="rounded-card border border-border-subtle bg-surface"
    >
      <AppEmptyState
        title="当前场馆尚未开通运动项目"
        description="请先在场馆基础资料中至少选择 1 个经营运动项目，再配置对应的分时价格规则。"
      />
    </div>

    <!-- Main 2-Column Workbench: Left Target Tree (248px) + Right 7×24 Matrix Canvas -->
    <div v-else class="grid grid-cols-[248px_minmax(0,1fr)] gap-4 items-start">
      <!-- Left Target Tree -->
      <aside class="rounded-card border border-border-subtle bg-surface overflow-hidden">
        <!-- Group 1: Sport Default Prices -->
        <div class="border-b border-border-subtle px-3.5 py-2.5 bg-surface-subtle">
          <div class="flex items-center justify-between">
            <span class="text-xs font-semibold text-ink">项目默认价</span>
            <span class="text-[11px] text-ink-muted num-tabular">
              {{ sportTreeItems.filter((s) => s.summary.configured).length }}/{{ sportTreeItems.length }}
            </span>
          </div>
          <p class="mt-0.5 text-[11px] text-ink-muted">作为同项目下所有场地的基准价</p>
        </div>

        <div class="p-1.5 space-y-0.5 border-b border-border-subtle">
          <button
            v-for="item in sportTreeItems"
            :key="item.sportType"
            type="button"
            :class="[
              'w-full rounded-control px-2.5 py-2 text-left transition-colors',
              selectedTarget?.priceScope === 'SPORT_TYPE' &&
              selectedTarget.sportType === item.sportType
                ? 'bg-brand-soft text-brand'
                : 'text-ink hover:bg-surface-hover',
            ]"
            @click="selectSport(item.sportType)"
          >
            <div class="flex items-center justify-between gap-2">
              <span class="text-[13px] font-semibold truncate">{{ item.label }}</span>
              <span
                v-if="hasWeeklySchedules && item.gapHours > 0"
                class="shrink-0 rounded-badge bg-status-warning-bg border border-status-warning-border px-1.5 py-0.5 text-[10px] font-semibold text-status-warning-text num-tabular"
              >
                缺 {{ item.gapHours }}h
              </span>
              <span
                v-else-if="item.summary.configured"
                class="h-2 w-2 shrink-0 rounded-full bg-status-success-dot"
                title="营业时段已覆盖"
              />
              <span
                v-else
                class="shrink-0 text-[10px] text-ink-muted"
              >
                未配置
              </span>
            </div>
            <div class="mt-0.5 flex items-center justify-between text-[11px] text-ink-muted num-tabular">
              <span class="truncate">
                {{
                  item.summary.configured
                    ? formatPriceRange(item.summary.minAmount, item.summary.maxAmount)
                    : '点击配置默认价'
                }}
              </span>
              <span class="shrink-0 ml-1">{{ item.courtCount }}块</span>
            </div>
          </button>
        </div>

        <!-- Group 2: Court-Specific Overrides -->
        <div class="border-b border-border-subtle px-3.5 py-2.5 bg-surface-subtle space-y-2">
          <div class="flex items-center justify-between">
            <span class="text-xs font-semibold text-ink">场地专属价</span>
            <span class="text-[11px] text-ink-muted num-tabular">
              已设 {{ courtTreeItems.filter((c) => c.summary.configured).length }}/{{ courtTreeItems.length }}
            </span>
          </div>

          <!-- Compact Court Filter when multiple courts exist -->
          <div v-if="courtTreeItems.length > 6" class="relative">
            <Search
              class="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-ink-muted"
              :stroke-width="1.5"
              aria-hidden="true"
            />
            <input
              v-model="courtKeyword"
              type="text"
              placeholder="搜索编号或项目..."
              class="h-7 w-full rounded-control border border-border-default bg-surface pl-7 pr-2 text-xs text-ink placeholder:text-ink-placeholder outline-none focus:border-brand"
            />
          </div>

          <div v-if="sportTreeItems.length > 1 && courtTreeItems.length > 0" class="flex flex-wrap gap-1">
            <button
              type="button"
              :class="[
                'rounded px-1.5 py-0.5 text-[11px] transition-colors',
                courtSportFilter === 'ALL'
                  ? 'bg-brand text-white font-medium'
                  : 'bg-surface border border-border-subtle text-ink-secondary hover:text-ink',
              ]"
              @click="courtSportFilter = 'ALL'"
            >
              全部
            </button>
            <button
              v-for="sp in sportTreeItems"
              :key="sp.sportType"
              type="button"
              :class="[
                'rounded px-1.5 py-0.5 text-[11px] transition-colors',
                courtSportFilter === sp.sportType
                  ? 'bg-brand text-white font-medium'
                  : 'bg-surface border border-border-subtle text-ink-secondary hover:text-ink',
              ]"
              @click="courtSportFilter = sp.sportType"
            >
              {{ sp.label }}
            </button>
          </div>
        </div>

        <div class="max-h-[420px] overflow-y-auto p-1.5 space-y-0.5">
          <p
            v-if="filteredCourtTreeItems.length === 0"
            class="px-3 py-6 text-center text-xs text-ink-muted"
          >
            {{ courtTreeItems.length === 0 ? '暂未添加场地' : '无匹配场地' }}
          </p>

          <button
            v-for="item in filteredCourtTreeItems"
            :key="item.court.courtId"
            type="button"
            :class="[
              'w-full rounded-control px-2.5 py-2 text-left transition-colors',
              selectedTarget?.priceScope === 'COURT' &&
              selectedTarget.courtId === item.court.courtId
                ? 'bg-brand-soft text-brand'
                : 'text-ink hover:bg-surface-hover',
              item.court.courtStatus === 'DISABLED' ? 'opacity-65' : '',
            ]"
            @click="selectCourt(item.court)"
          >
            <div class="flex items-center justify-between gap-1.5">
              <span class="text-xs font-medium truncate">{{ item.displayName }}</span>
              <span
                :class="[
                  'shrink-0 rounded px-1.5 py-0.5 text-[10px] font-medium',
                  item.summary.configured
                    ? 'bg-brand-soft text-brand border border-brand-border'
                    : 'bg-surface-muted text-ink-muted',
                ]"
              >
                {{ item.summary.configured ? '专属价' : '沿用默认' }}
              </span>
            </div>
            <div class="mt-0.5 flex items-center justify-between text-[11px] text-ink-muted num-tabular">
              <span class="truncate">
                {{
                  item.summary.configured
                    ? formatPriceRange(item.summary.minAmount, item.summary.maxAmount)
                    : item.parentSportSummary.configured
                      ? `沿用 ${formatPriceRange(item.parentSportSummary.minAmount, item.parentSportSummary.maxAmount)}`
                      : '项目未设默认价'
                }}
              </span>
              <span
                v-if="item.court.courtStatus === 'DISABLED'"
                class="shrink-0 text-[10px] text-ink-disabled"
              >
                停用
              </span>
            </div>
          </button>
        </div>
      </aside>

      <!-- Right 7×24 Pricing Matrix & Special Dates Workbench -->
      <section class="rounded-card border border-border-subtle bg-surface overflow-hidden min-w-0">
        <!-- Workbench Header -->
        <div class="border-b border-border-subtle px-5 py-4 space-y-3">
          <div class="flex items-start justify-between gap-4">
            <div class="min-w-0 space-y-1">
              <div class="flex flex-wrap items-center gap-2">
                <h2 class="text-[15px] font-semibold text-ink">
                  {{
                    activeSportItem
                      ? `${activeSportItem.label} · 项目默认价`
                      : activeCourtItem
                        ? `${activeCourtItem.displayName} · 场地专属价`
                        : '分时价格配置'
                  }}
                </h2>

                <StatusBadge
                  v-if="activeSportItem"
                  :label="activeSportItem.summary.configured ? '已配置' : '待配置'"
                  :tone="activeSportItem.summary.configured ? 'success' : 'neutral'"
                  compact
                />
                <StatusBadge
                  v-else-if="activeCourtItem"
                  :label="activeCourtItem.summary.configured ? '已配专属价' : '沿用项目默认'"
                  :tone="activeCourtItem.summary.configured ? 'info' : 'neutral'"
                  compact
                />
                <StatusBadge
                  v-if="hasWeeklySchedules && totalActiveGapHours > 0"
                  :label="`${totalActiveGapHours} 小时营业未定价`"
                  tone="warning"
                  compact
                />
              </div>

              <div class="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-ink-muted num-tabular">
                <span v-if="activeSportItem">
                  价格区间：<strong class="font-semibold text-ink">{{
                    formatPriceRange(
                      activeSportItem.summary.minAmount,
                      activeSportItem.summary.maxAmount,
                    )
                  }}</strong>
                </span>
                <span v-else-if="activeCourtItem">
                  专属价区间：<strong class="font-semibold text-ink">{{
                    formatPriceRange(
                      activeCourtItem.summary.minAmount,
                      activeCourtItem.summary.maxAmount,
                    )
                  }}</strong>
                </span>
                <span>常规规则 {{ activeWeeklyRules.length }} 条</span>
                <span>特殊日期 {{ activeSpecialRules.length }} 条</span>
              </div>
            </div>

            <div class="flex items-center gap-2 shrink-0">
              <AppButton variant="ghost" size="sm" :loading="loading" @click="fetchData">
                <template #icon>
                  <RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
                </template>
                刷新
              </AppButton>
              <AppButton
                v-if="!readonly"
                variant="primary"
                size="sm"
                :disabled="!canWrite || !editorTarget"
                @click="openCreateDrawer({ calendarScope: calendarMode })"
              >
                <template #icon>
                  <Plus class="h-3.5 w-3.5" :stroke-width="1.75" aria-hidden="true" />
                </template>
                {{ calendarMode === 'WEEKLY' ? '新增常规价格' : '新增特殊日期价格' }}
              </AppButton>
            </div>
          </div>

          <!-- Court Priority Inheritance Hint -->
          <div
            v-if="activeCourtItem"
            class="flex items-center justify-between gap-3 rounded-control border border-border-subtle bg-surface-subtle px-3 py-2 text-xs text-ink-secondary"
          >
            <div class="flex items-center gap-2 min-w-0">
              <Layers class="h-3.5 w-3.5 shrink-0 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
              <span class="truncate">
                计价优先级：特殊日期专属价 &gt; 常规星期专属价 &gt; 「{{ activeCourtItem.sportLabel }}」默认价（<span class="font-medium text-ink num-tabular">{{
                  formatPriceRange(
                    activeCourtItem.parentSportSummary.minAmount,
                    activeCourtItem.parentSportSummary.maxAmount,
                  )
                }}</span>）
              </span>
            </div>
            <button
              type="button"
              class="shrink-0 font-medium text-brand hover:underline"
              @click="selectSport(activeCourtItem.court.sportType)"
            >
              查看项目默认价 →
            </button>
          </div>

          <!-- Mode & View Switcher Toolbar -->
          <div class="flex items-center justify-between gap-3 pt-1">
            <div
              class="inline-flex rounded-control border border-border-default bg-surface-subtle p-0.5"
              role="tablist"
              aria-label="价格规则日期维度"
            >
              <button
                type="button"
                role="tab"
                :aria-selected="calendarMode === 'WEEKLY'"
                :class="[
                  'h-7 rounded-[4px] px-3 text-xs font-medium transition-colors',
                  calendarMode === 'WEEKLY'
                    ? 'bg-surface text-brand shadow-xs font-semibold'
                    : 'text-ink-secondary hover:text-ink',
                ]"
                @click="calendarMode = 'WEEKLY'; inspectedInfo = null"
              >
                常规星期（7×24 矩阵）
              </button>
              <button
                type="button"
                role="tab"
                :aria-selected="calendarMode === 'SPECIAL_DATE'"
                :class="[
                  'inline-flex items-center gap-1.5 h-7 rounded-[4px] px-3 text-xs font-medium transition-colors',
                  calendarMode === 'SPECIAL_DATE'
                    ? 'bg-surface text-brand shadow-xs font-semibold'
                    : 'text-ink-secondary hover:text-ink',
                ]"
                @click="calendarMode = 'SPECIAL_DATE'; inspectedInfo = null"
              >
                <span>特殊日期规则</span>
                <span
                  class="rounded px-1.5 py-0.5 text-[10px] leading-none num-tabular bg-surface-muted text-ink-muted"
                >
                  {{ activeSpecialRules.length }}
                </span>
              </button>
            </div>

            <div v-if="calendarMode === 'WEEKLY'" class="flex items-center gap-2">
              <div
                v-if="weeklyDisplayMode === 'matrix'"
                class="inline-flex rounded-control border border-border-default bg-surface-subtle p-0.5 text-[11px]"
              >
                <button
                  type="button"
                  :class="[
                    'h-6 rounded-[4px] px-2 font-medium transition-colors',
                    axisRangeMode === 'smart'
                      ? 'bg-surface text-ink shadow-xs font-semibold'
                      : 'text-ink-muted hover:text-ink',
                  ]"
                  @click="axisRangeMode = 'smart'"
                >
                  营业视窗
                </button>
                <button
                  type="button"
                  :class="[
                    'h-6 rounded-[4px] px-2 font-medium transition-colors',
                    axisRangeMode === 'full'
                      ? 'bg-surface text-ink shadow-xs font-semibold'
                      : 'text-ink-muted hover:text-ink',
                  ]"
                  @click="axisRangeMode = 'full'"
                >
                  全天 00–23
                </button>
              </div>

              <div class="inline-flex rounded-control border border-border-default bg-surface-subtle p-0.5">
                <button
                  type="button"
                  :aria-pressed="weeklyDisplayMode === 'matrix'"
                  title="7×24 可视化时间轴矩阵"
                  :class="[
                    'inline-flex items-center gap-1 h-6 rounded-[4px] px-2 text-xs font-medium transition-colors',
                    weeklyDisplayMode === 'matrix'
                      ? 'bg-surface text-brand shadow-xs font-semibold'
                      : 'text-ink-muted hover:text-ink',
                  ]"
                  @click="weeklyDisplayMode = 'matrix'"
                >
                  <Grid2x2 class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
                  <span>矩阵</span>
                </button>
                <button
                  type="button"
                  :aria-pressed="weeklyDisplayMode === 'list'"
                  title="按表格查看规则明细"
                  :class="[
                    'inline-flex items-center gap-1 h-6 rounded-[4px] px-2 text-xs font-medium transition-colors',
                    weeklyDisplayMode === 'list'
                      ? 'bg-surface text-brand shadow-xs font-semibold'
                      : 'text-ink-muted hover:text-ink',
                  ]"
                  @click="weeklyDisplayMode = 'list'"
                >
                  <List class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
                  <span>明细</span>
                </button>
              </div>
            </div>
          </div>
        </div>

        <!-- Loading Skeleton -->
        <div v-if="loading && allRules.length === 0" class="p-5 space-y-2.5">
          <div v-for="idx in 7" :key="idx" class="flex items-center gap-3">
            <AppSkeleton width="68px" height="28px" />
            <AppSkeleton class="flex-1" height="36px" />
          </div>
        </div>

        <!-- Mode 1: Weekly Rules -->
        <template v-else-if="calendarMode === 'WEEKLY'">
          <!-- Sub-mode A: 7×24 Visual Horizontal Time-Axis Matrix -->
          <div v-if="weeklyDisplayMode === 'matrix'" class="p-5 space-y-3">
            <AppInlineAlert
              v-if="!hasWeeklySchedules"
              tone="info"
              compact
              description="当前场馆尚未保存常规营业排期；保存排期后，矩阵将自动交叉比对并高亮未定价的营业空窗。"
            />

            <!-- Legend Bar -->
            <div class="flex flex-wrap items-center justify-between gap-2 text-[11px] text-ink-muted">
              <div class="flex flex-wrap items-center gap-4">
                <span class="inline-flex items-center gap-1.5">
                  <span class="h-3 w-4 rounded-[3px] bg-brand-soft border border-brand-border" />
                  <span>{{ activeCourtItem ? '场地专属价' : '已配置项目价' }}</span>
                </span>
                <span v-if="activeCourtItem" class="inline-flex items-center gap-1.5">
                  <span class="h-3 w-4 rounded-[3px] bg-surface-subtle border border-dashed border-border-strong" />
                  <span>沿用项目默认价</span>
                </span>
                <span v-if="hasWeeklySchedules" class="inline-flex items-center gap-1.5">
                  <span class="h-3 w-4 rounded-[3px] pricing-gap-pattern border border-dashed border-status-warning-border" />
                  <span>营业未定价空窗</span>
                </span>
                <span v-if="hasWeeklySchedules" class="inline-flex items-center gap-1.5">
                  <span class="h-3 w-4 rounded-[3px] pricing-rest-pattern border border-border-subtle" />
                  <span>非营业/休息时段</span>
                </span>
              </div>
              <span v-if="canWrite">
                点击色块编辑或删除，点击未定价空窗直接补配
              </span>
              <span v-else>
                只读模式：点击任意时段可查看详情
              </span>
            </div>

            <!-- Horizontal Scroll Safety Wrapper for Full 24h Mode -->
            <div class="overflow-x-auto pb-1">
              <div :class="axisRangeMode === 'full' ? 'min-w-[820px]' : 'min-w-[640px]'">
                <!-- Hour Tick Header -->
                <div
                  :class="[
                    'grid items-end gap-2 pb-2',
                    canWrite
                      ? 'grid-cols-[84px_minmax(0,1fr)_32px]'
                      : 'grid-cols-[84px_minmax(0,1fr)]',
                  ]"
                >
                  <span class="text-[11px] font-medium text-ink-muted">星期 / 营业</span>
                  <div class="relative h-4">
                    <span
                      v-for="h in axisHours"
                      :key="h"
                      :class="[
                        'absolute top-0 text-[10px] text-ink-muted num-tabular select-none',
                        h === axisBounds.start
                          ? 'translate-x-0'
                          : h === axisBounds.end
                            ? '-translate-x-full'
                            : '-translate-x-1/2',
                      ]"
                      :style="{ left: `${((h - axisBounds.start) / axisSpan) * 100}%` }"
                    >
                      <template v-if="axisRangeMode === 'smart' || h % 2 === 0 || h === axisBounds.end">
                        {{ String(h).padStart(2, '0') }}
                      </template>
                    </span>
                  </div>
                  <span v-if="canWrite" />
                </div>

                <!-- 7 Weekday Tracks -->
                <div class="space-y-1.5">
                  <div
                    v-for="row in matrixRows"
                    :key="row.weekday"
                    :class="[
                      'grid items-center gap-2',
                      canWrite
                        ? 'grid-cols-[84px_minmax(0,1fr)_32px]'
                        : 'grid-cols-[84px_minmax(0,1fr)]',
                    ]"
                  >
                    <!-- Row label -->
                    <div class="pr-1">
                      <div class="flex items-center gap-1">
                        <span class="text-xs font-semibold text-ink">{{ row.label }}</span>
                        <AlertTriangle
                          v-if="row.gapHours > 0"
                          class="h-3 w-3 text-status-warning-text shrink-0"
                          :stroke-width="1.75"
                          :title="`有 ${row.gapHours} 小时营业未定价`"
                        />
                      </div>
                      <div class="text-[10px] text-ink-muted num-tabular leading-tight">
                        {{ row.openTimeText }}
                      </div>
                    </div>

                    <!-- Timeline Track -->
                    <div
                      class="relative h-10 rounded-control border border-border-subtle bg-surface-subtle overflow-hidden"
                    >
                      <!-- Vertical hour gridlines -->
                      <div
                        v-for="h in axisHours.slice(1, -1)"
                        :key="`grid-${row.weekday}-${h}`"
                        class="pointer-events-none absolute top-0 bottom-0 w-px bg-border-subtle/70"
                        :style="{ left: `${((h - axisBounds.start) / axisSpan) * 100}%` }"
                      />

                      <!-- Segments -->
                      <template v-for="seg in row.segments" :key="seg.key">
                        <!-- Rest / Off-hour -->
                        <div
                          v-if="seg.type === 'rest'"
                          class="absolute top-0 bottom-0 pricing-rest-pattern"
                          :style="segmentPositionStyle(seg)"
                        />

                        <!-- Configured explicit price band -->
                        <button
                          v-else-if="seg.type === 'configured' && seg.rule"
                          type="button"
                          class="absolute top-1 bottom-1 flex items-center justify-center gap-1 overflow-hidden rounded-[4px] border border-brand-border bg-brand-soft px-1.5 text-brand transition-colors hover:border-brand hover:bg-brand-soft-active"
                          :style="segmentPositionStyle(seg)"
                          :title="`${row.label} ${seg.rule.startTime}–${seg.rule.endTime} · ${formatPriceAmount(seg.rule.amount)}/时${canWrite ? '（点击编辑或删除）' : ''}`"
                          @click="handleSegmentClick(row, seg)"
                        >
                          <span class="truncate text-xs font-semibold num-tabular">
                            {{ formatCurrencyCompact(seg.rule.amount) }}
                          </span>
                          <span
                            v-if="seg.endHour - seg.startHour >= 3"
                            class="truncate text-[10px] opacity-80 num-tabular"
                          >
                            {{ String(seg.startHour).padStart(2, '0') }}–{{ String(seg.endHour).padStart(2, '0') }}
                          </span>
                        </button>

                        <!-- Inherited parent sport default band (Court view only) -->
                        <button
                          v-else-if="seg.type === 'inherited' && seg.rule"
                          type="button"
                          class="absolute top-1 bottom-1 flex items-center justify-center gap-1 overflow-hidden rounded-[4px] border border-dashed border-border-strong bg-surface/90 px-1.5 text-ink-secondary transition-colors hover:border-brand hover:text-brand"
                          :style="segmentPositionStyle(seg)"
                          :title="`${row.label} ${formatHour(seg.startHour)}–${formatHour(seg.endHour)} 沿用项目默认价 ${formatPriceAmount(seg.rule.amount)}/时${canWrite ? '（点击设专属覆盖价）' : ''}`"
                          @click="handleSegmentClick(row, seg)"
                        >
                          <span class="truncate text-[11px] font-medium num-tabular">
                            {{ seg.endHour - seg.startHour >= 3 ? '沿用 ' : '' }}{{ formatCurrencyCompact(seg.rule.amount) }}
                          </span>
                        </button>

                        <!-- Unpriced operating gap -->
                        <button
                          v-else-if="seg.type === 'gap'"
                          type="button"
                          class="absolute top-1 bottom-1 flex items-center justify-center overflow-hidden rounded-[4px] border border-dashed border-status-warning-border pricing-gap-pattern px-1 text-status-warning-text transition-colors hover:border-status-warning-dot"
                          :style="segmentPositionStyle(seg)"
                          :title="`${row.label} ${formatHour(seg.startHour)}–${formatHour(seg.endHour)} 处于营业时间但尚未定价${canWrite ? '（点击立即补配）' : ''}`"
                          @click="handleSegmentClick(row, seg)"
                        >
                          <span class="truncate text-[11px] font-semibold">
                            {{ seg.endHour - seg.startHour >= 2 ? (canWrite ? '+ 未定价' : '未定价') : '!' }}
                          </span>
                        </button>
                      </template>
                    </div>

                    <!-- Quick Add Button for Weekday -->
                    <button
                      v-if="canWrite"
                      type="button"
                      class="flex h-7 w-7 items-center justify-center rounded-control border border-border-subtle bg-surface text-ink-muted transition-colors hover:border-brand hover:bg-brand-soft hover:text-brand"
                      :title="`为${row.label}新增价格规则`"
                      :aria-label="`为${row.label}新增价格规则`"
                      @click="
                        openCreateDrawer({
                          calendarScope: 'WEEKLY',
                          weekday: row.weekday,
                          startTime: row.openHour !== null ? formatHour(row.openHour) : '08:00',
                          endTime: row.closeHour !== null ? formatHour(row.closeHour) : '22:00',
                        })
                      "
                    >
                      <Plus class="h-3.5 w-3.5" :stroke-width="1.75" aria-hidden="true" />
                    </button>
                  </div>
                </div>
              </div>
            </div>

            <!-- Readonly / Segment Inspection Bar -->
            <AppInlineAlert
              v-if="inspectedInfo"
              :tone="inspectedInfo.tone === 'neutral' ? 'info' : inspectedInfo.tone"
              compact
              :title="inspectedInfo.title"
              :description="inspectedInfo.detail"
            />
          </div>

          <!-- Sub-mode B: Weekly Rules Tabular List -->
          <div v-else>
            <AppDataTable
              :columns="weeklyListColumns"
              :rows="activeWeeklyRules"
              :loading="loading"
              row-key="priceRuleId"
              min-table-width="640px"
            >
              <template #cell-weekday="{ row }">
                <span class="font-medium text-ink">
                  每{{ WEEKDAY_LABEL_MAP[(row as PriceRuleItem).weekday ?? 1] }}
                </span>
              </template>

              <template #cell-timeRange="{ row }">
                <span class="font-medium text-ink num-tabular">
                  {{ (row as PriceRuleItem).startTime }} – {{ (row as PriceRuleItem).endTime }}
                </span>
              </template>

              <template #cell-slots="{ row }">
                <span class="text-ink-secondary num-tabular">
                  {{
                    calculateHourlySlots(
                      (row as PriceRuleItem).startTime,
                      (row as PriceRuleItem).endTime,
                    )
                  }}
                  小时
                </span>
              </template>

              <template #cell-amount="{ row }">
                <span class="font-semibold text-ink num-tabular">
                  {{ formatPriceAmount((row as PriceRuleItem).amount) }}
                </span>
              </template>

              <template #cell-actions="{ row }">
                <div class="flex items-center justify-end gap-1">
                  <AppButton
                    variant="ghost"
                    size="sm"
                    :disabled="!canWrite"
                    @click="openEditDrawer(row as PriceRuleItem)"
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
                    :loading="deletingId === (row as PriceRuleItem).priceRuleId"
                    @click="requestDeleteRule(row as PriceRuleItem)"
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
                  :title="activeCourtItem ? '暂未设置场地专属常规价' : '暂未设置常规星期价格'"
                  :description="
                    activeCourtItem
                      ? '当前场地自动沿用所属运动项目的默认价格；如需差异化定价可点击右上角新增。'
                      : '尚未配置常规星期价格规则，未定价时段消费端将无法预约。'
                  "
                  compact
                >
                  <template v-if="!readonly && canWrite" #actions>
                    <AppButton
                      variant="primary"
                      size="sm"
                      @click="openCreateDrawer({ calendarScope: 'WEEKLY' })"
                    >
                      新增常规价格规则
                    </AppButton>
                  </template>
                </AppEmptyState>
              </template>
            </AppDataTable>
          </div>
        </template>

        <!-- Mode 2: Special Date Pricing Rules -->
        <div v-else>
          <div
            v-if="activeCourtItem && parentSportSpecialCount > 0"
            class="px-5 pt-4"
          >
            <AppInlineAlert
              tone="info"
              compact
              :description="`所属项目「${activeCourtItem.sportLabel}」已配置 ${parentSportSpecialCount} 条特殊日期默认价；本场地若未单独覆盖，将在对应日期继承项目特殊日期价。`"
            />
          </div>

          <AppDataTable
            :columns="specialColumns"
            :rows="activeSpecialRules"
            :loading="loading"
            row-key="priceRuleId"
            min-table-width="640px"
          >
            <template #cell-businessDate="{ row }">
              <div class="flex items-center gap-2">
                <span class="font-medium text-ink num-tabular">
                  {{ (row as PriceRuleItem).businessDate }}
                </span>
                <span class="rounded bg-surface-muted px-1.5 py-0.5 text-[11px] text-ink-muted">
                  {{ formatBusinessDateWeekday((row as PriceRuleItem).businessDate) }}
                </span>
              </div>
            </template>

            <template #cell-timeRange="{ row }">
              <span class="font-medium text-ink num-tabular">
                {{ (row as PriceRuleItem).startTime }} – {{ (row as PriceRuleItem).endTime }}
              </span>
            </template>

            <template #cell-slots="{ row }">
              <span class="text-ink-secondary num-tabular">
                {{
                  calculateHourlySlots(
                    (row as PriceRuleItem).startTime,
                    (row as PriceRuleItem).endTime,
                  )
                }}
                小时
              </span>
            </template>

            <template #cell-amount="{ row }">
              <span class="font-semibold text-ink num-tabular">
                {{ formatPriceAmount((row as PriceRuleItem).amount) }}
              </span>
            </template>

            <template #cell-actions="{ row }">
              <div class="flex items-center justify-end gap-1">
                <AppButton
                  variant="ghost"
                  size="sm"
                  :disabled="!canWrite"
                  @click="openEditDrawer(row as PriceRuleItem)"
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
                  :loading="deletingId === (row as PriceRuleItem).priceRuleId"
                  @click="requestDeleteRule(row as PriceRuleItem)"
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
                title="暂未设置特殊日期价格"
                description="遇到法定节假日或赛事活动调价时，可在此为指定日期配置覆盖价格（优先级高于常规星期价）。"
                compact
              >
                <template #icon>
                  <CalendarDays class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
                </template>
                <template v-if="!readonly && canWrite" #actions>
                  <AppButton
                    variant="secondary"
                    size="sm"
                    @click="openCreateDrawer({ calendarScope: 'SPECIAL_DATE' })"
                  >
                    新增特殊日期价格
                  </AppButton>
                </template>
              </AppEmptyState>
            </template>
          </AppDataTable>
        </div>
      </section>
    </div>

    <!-- Price Rule Editor Right Drawer -->
    <PriceRuleEditorDialog
      v-model="editorVisible"
      :venue-id="venue.venueId"
      :venue-zone-id="venue.zoneId"
      :target="editorTarget"
      :editing-rule="editingRule"
      :initial-calendar-scope="initialCalendarScope"
      :initial-weekday="initialWeekday"
      :initial-start-time="initialStartTime"
      :initial-end-time="initialEndTime"
      :existing-rules="allRules"
      :can-write="canWrite"
      @saved="handleRuleSaved"
      @delete="requestDeleteRule"
    />

    <!-- Delete Price Rule Confirmation Modal -->
    <AppConfirmModal
      v-model:open="deleteConfirmOpen"
      title="确认删除价格规则"
      :subtitle="editorTarget?.title"
      :description="
        pendingDeleteRule
          ? `确定删除「${formatRuleDeleteSummary(pendingDeleteRule)}」的价格规则吗？`
          : ''
      "
      impact-warning="删除后不影响已生成订单的历史价格快照；若该区间无上级默认价覆盖，消费端将不可预约对应时段。"
      tone="danger"
      confirm-text="确认删除"
      :busy="Boolean(deletingId)"
      @confirm="confirmDeleteRule"
    />
  </div>
</template>

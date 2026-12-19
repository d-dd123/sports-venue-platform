<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import { Trash2 } from 'lucide-vue-next';
import { pricingApi } from '@/api/pricing';
import {
  AppButton,
  AppConfirmModal,
  AppDatePicker,
  AppDrawer,
  AppInlineAlert,
  AppInput,
  AppSelect,
  StatusBadge,
  type SelectOption,
} from '@/components/ui';
import { useAppToast } from '@/domain/portalTheme';
import { isApiRequestError } from '@/types/api';
import {
  formatPriceAmount,
  type CalendarScope,
  type PriceRuleEditorTarget,
  type PriceRuleItem,
  type PriceRuleUpsertRequest,
} from '@/types/pricing';
import {
  HOURLY_CLOSE_OPTIONS,
  HOURLY_OPEN_OPTIONS,
  WEEKDAY_LABEL_MAP,
  calculateHourlySlots,
} from '@/types/schedule';
import { getVenueNowParts } from '@/utils/venueBookingView';

const props = withDefaults(
  defineProps<{
    modelValue: boolean;
    venueId: string;
    venueZoneId?: string;
    target: PriceRuleEditorTarget | null;
    editingRule: PriceRuleItem | null;
    initialCalendarScope: CalendarScope;
    initialWeekday: number;
    initialStartTime?: string;
    initialEndTime?: string;
    existingRules: PriceRuleItem[];
    canWrite: boolean;
  }>(),
  {
    venueZoneId: 'Asia/Shanghai',
    initialStartTime: '08:00',
    initialEndTime: '22:00',
  },
);

const emit = defineEmits<{
  'update:modelValue': [visible: boolean];
  saved: [];
  delete: [rule: PriceRuleItem];
}>();

const toast = useAppToast();

const submitting = ref(false);
const formError = ref('');
const overlapConfirmOpen = ref(false);

const fieldErrors = reactive<{
  weekdays: string;
  businessDate: string;
  time: string;
  amount: string;
}>({
  weekdays: '',
  businessDate: '',
  time: '',
  amount: '',
});

const form = reactive<{
  calendarScope: CalendarScope;
  weekday: number;
  selectedWeekdays: number[];
  businessDate: string;
  startTime: string;
  endTime: string;
  amountText: string;
}>({
  calendarScope: 'WEEKLY',
  weekday: 1,
  selectedWeekdays: [1],
  businessDate: '',
  startTime: '08:00',
  endTime: '22:00',
  amountText: '60',
});

const QUICK_PRICE_PRESETS = [40, 60, 80, 100, 120, 150];
const ALL_WEEKDAYS = [1, 2, 3, 4, 5, 6, 7];

const openTimeOptions: SelectOption<string>[] = HOURLY_OPEN_OPTIONS.map((t) => ({
  label: t,
  value: t,
}));

const weekdaySelectOptions: SelectOption<number>[] = ALL_WEEKDAYS.map((day) => ({
  label: `每${WEEKDAY_LABEL_MAP[day]}`,
  value: day,
}));

const isEditMode = computed(() => Boolean(props.editingRule));

const venueToday = computed(
  () => getVenueNowParts(props.venueZoneId || 'Asia/Shanghai').dateStr,
);

const drawerTitle = computed(() => {
  const prefix = isEditMode.value ? '编辑' : '新增';
  if (!props.target) return `${prefix}价格规则`;
  return props.target.priceScope === 'COURT'
    ? `${prefix}场地专属价格`
    : `${prefix}项目默认价格`;
});

const drawerSubtitle = computed(() => {
  if (!props.target) return '';
  return `${props.target.title} · 按 60 分钟整点时间片计价`;
});

const slotCount = computed(() => calculateHourlySlots(form.startTime, form.endTime));

const activeWeekdays = computed<number[]>(() => {
  if (form.calendarScope !== 'WEEKLY') return [];
  if (isEditMode.value) return [form.weekday];
  return [...form.selectedWeekdays].sort((a, b) => a - b);
});

const closeTimeOptions = computed<SelectOption<string>[]>(() =>
  HOURLY_CLOSE_OPTIONS.filter((t) => t > form.startTime).map((t) => ({
    label: t,
    value: t,
  })),
);

interface OverlapGroupItem {
  dayLabel: string;
  rule: PriceRuleItem;
}

const overlappingItems = computed<OverlapGroupItem[]>(() => {
  if (!props.target || form.startTime >= form.endTime) {
    return [];
  }
  if (form.calendarScope === 'SPECIAL_DATE' && !form.businessDate) {
    return [];
  }
  if (form.calendarScope === 'WEEKLY' && activeWeekdays.value.length === 0) {
    return [];
  }
  const activeTarget = props.target;
  const results: OverlapGroupItem[] = [];

  for (const item of props.existingRules) {
    if (props.editingRule && item.priceRuleId === props.editingRule.priceRuleId) {
      continue;
    }
    if (item.priceScope !== activeTarget.priceScope || item.calendarScope !== form.calendarScope) {
      continue;
    }
    if (activeTarget.priceScope === 'SPORT_TYPE' && item.sportType !== activeTarget.sportType) {
      continue;
    }
    if (activeTarget.priceScope === 'COURT' && item.courtId !== activeTarget.courtId) {
      continue;
    }
    if (form.calendarScope === 'WEEKLY') {
      if (!item.weekday || !activeWeekdays.value.includes(item.weekday)) {
        continue;
      }
    } else if (item.businessDate !== form.businessDate) {
      continue;
    }
    if (item.startTime < form.endTime && item.endTime > form.startTime) {
      results.push({
        dayLabel:
          item.calendarScope === 'WEEKLY' && item.weekday
            ? `每${WEEKDAY_LABEL_MAP[item.weekday]}`
            : item.businessDate || '特殊日期',
        rule: item,
      });
    }
  }
  return results;
});

const overlapSummaryText = computed(() => {
  const preview = overlappingItems.value
    .slice(0, 6)
    .map(
      (entry) =>
        `${entry.dayLabel} ${entry.rule.startTime}–${entry.rule.endTime}（${formatPriceAmount(entry.rule.amount)}）`,
    )
    .join('；');
  if (overlappingItems.value.length > 6) {
    return `${preview} 等共 ${overlappingItems.value.length} 条区间`;
  }
  return preview;
});

function clearErrors(): void {
  formError.value = '';
  fieldErrors.weekdays = '';
  fieldErrors.businessDate = '';
  fieldErrors.time = '';
  fieldErrors.amount = '';
}

function handleStartTimeChange(nextStart: string): void {
  form.startTime = nextStart;
  fieldErrors.time = '';
  if (form.endTime <= form.startTime) {
    const nextEnd = HOURLY_CLOSE_OPTIONS.find((t) => t > form.startTime);
    if (nextEnd) {
      form.endTime = nextEnd;
    }
  }
}

function toggleWeekday(day: number): void {
  fieldErrors.weekdays = '';
  if (form.selectedWeekdays.includes(day)) {
    form.selectedWeekdays = form.selectedWeekdays.filter((d) => d !== day);
  } else {
    form.selectedWeekdays = [...form.selectedWeekdays, day].sort((a, b) => a - b);
  }
}

function selectWeekdayPreset(days: number[]): void {
  fieldErrors.weekdays = '';
  form.selectedWeekdays = [...days];
}

function parseValidatedAmount(): number | null {
  const raw = form.amountText.trim();
  if (!raw) {
    fieldErrors.amount = '请输入每小时单价';
    return null;
  }
  if (!/^\d+(\.\d{1,2})?$/.test(raw)) {
    fieldErrors.amount = '单价须为合法数字，最多保留 2 位小数';
    return null;
  }
  const numeric = Number(raw);
  if (!Number.isFinite(numeric) || numeric < 0 || numeric > 99999999.99) {
    fieldErrors.amount = '单价须在 0.00 ~ 99999999.99 元之间';
    return null;
  }
  return Number(numeric.toFixed(2));
}

function initForm(): void {
  clearErrors();
  overlapConfirmOpen.value = false;
  if (props.editingRule) {
    form.calendarScope = props.editingRule.calendarScope;
    form.weekday = props.editingRule.weekday ?? 1;
    form.selectedWeekdays = [props.editingRule.weekday ?? 1];
    form.businessDate = props.editingRule.businessDate ?? '';
    form.startTime = props.editingRule.startTime;
    form.endTime = props.editingRule.endTime;
    form.amountText = String(Number(props.editingRule.amount));
  } else {
    const safeDay =
      props.initialWeekday >= 1 && props.initialWeekday <= 7 ? props.initialWeekday : 1;
    form.calendarScope = props.initialCalendarScope;
    form.weekday = safeDay;
    form.selectedWeekdays = [safeDay];
    form.businessDate = '';
    form.startTime = props.initialStartTime || '08:00';
    const candidateEnd = props.initialEndTime || '22:00';
    form.endTime =
      candidateEnd > form.startTime
        ? candidateEnd
        : (HOURLY_CLOSE_OPTIONS.find((t) => t > form.startTime) ?? '23:00');
    form.amountText = '60';
  }
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) {
      initForm();
    }
  },
  { immediate: true },
);

function handleClose(): void {
  if (submitting.value) return;
  emit('update:modelValue', false);
}

function validateBeforeSubmit(): number | null {
  clearErrors();
  let valid = true;

  if (form.calendarScope === 'WEEKLY') {
    if (!isEditMode.value && form.selectedWeekdays.length === 0) {
      fieldErrors.weekdays = '请至少选择 1 个适用星期';
      valid = false;
    }
  } else {
    if (!form.businessDate) {
      fieldErrors.businessDate = '请选择适用特殊日期';
      valid = false;
    } else if (!isEditMode.value && form.businessDate < venueToday.value) {
      fieldErrors.businessDate = `特殊日期不可早于场馆当前日期（${venueToday.value}）`;
      valid = false;
    }
  }

  if (!form.startTime || !form.endTime || form.startTime >= form.endTime) {
    fieldErrors.time = '结束时间必须晚于开始时间';
    valid = false;
  }

  const parsedAmount = parseValidatedAmount();
  if (parsedAmount === null) {
    valid = false;
  }

  return valid ? parsedAmount : null;
}

function handleFormSubmit(): void {
  if (submitting.value || !props.canWrite || !props.target) return;
  const amount = validateBeforeSubmit();
  if (amount === null) return;

  if (overlappingItems.value.length > 0) {
    overlapConfirmOpen.value = true;
    return;
  }
  void executeSave(amount);
}

function confirmOverlapAndSave(): void {
  const amount = validateBeforeSubmit();
  if (amount === null) {
    overlapConfirmOpen.value = false;
    return;
  }
  void executeSave(amount);
}

async function executeSave(amount: number): Promise<void> {
  if (submitting.value || !props.canWrite || !props.target) return;
  submitting.value = true;
  formError.value = '';
  try {
    if (props.editingRule) {
      const payload: PriceRuleUpsertRequest = {
        priceScope: props.target.priceScope,
        sportType: props.target.priceScope === 'SPORT_TYPE' ? props.target.sportType : undefined,
        courtId: props.target.priceScope === 'COURT' ? props.target.courtId : undefined,
        calendarScope: form.calendarScope,
        weekday: form.calendarScope === 'WEEKLY' ? form.weekday : undefined,
        businessDate: form.calendarScope === 'SPECIAL_DATE' ? form.businessDate : undefined,
        startTime: form.startTime,
        endTime: form.endTime,
        amount,
      };
      await pricingApi.updatePriceRule(props.venueId, props.editingRule.priceRuleId, payload);
      overlapConfirmOpen.value = false;
      toast.success('价格规则已更新');
      emit('update:modelValue', false);
      emit('saved');
      return;
    }

    if (form.calendarScope === 'SPECIAL_DATE') {
      const payload: PriceRuleUpsertRequest = {
        priceScope: props.target.priceScope,
        sportType: props.target.priceScope === 'SPORT_TYPE' ? props.target.sportType : undefined,
        courtId: props.target.priceScope === 'COURT' ? props.target.courtId : undefined,
        calendarScope: 'SPECIAL_DATE',
        businessDate: form.businessDate,
        startTime: form.startTime,
        endTime: form.endTime,
        amount,
      };
      await pricingApi.createPriceRule(props.venueId, payload);
      overlapConfirmOpen.value = false;
      toast.success('特殊日期价格规则已保存');
      emit('update:modelValue', false);
      emit('saved');
      return;
    }

    // Batch sequential creation across selected weekdays (WEEKLY create mode)
    const days = [...activeWeekdays.value];
    let succeededCount = 0;
    const failedMessages: string[] = [];
    for (const day of days) {
      const payload: PriceRuleUpsertRequest = {
        priceScope: props.target.priceScope,
        sportType: props.target.priceScope === 'SPORT_TYPE' ? props.target.sportType : undefined,
        courtId: props.target.priceScope === 'COURT' ? props.target.courtId : undefined,
        calendarScope: 'WEEKLY',
        weekday: day,
        startTime: form.startTime,
        endTime: form.endTime,
        amount,
      };
      try {
        await pricingApi.createPriceRule(props.venueId, payload);
        succeededCount += 1;
      } catch (err) {
        const msg = isApiRequestError(err) ? err.message : '保存失败';
        failedMessages.push(`${WEEKDAY_LABEL_MAP[day]}：${msg}`);
      }
    }

    overlapConfirmOpen.value = false;
    if (failedMessages.length === 0) {
      toast.success(
        days.length > 1
          ? `已成功保存 ${succeededCount} 天的分时价格规则`
          : '价格规则已保存',
      );
      emit('update:modelValue', false);
      emit('saved');
    } else {
      if (succeededCount > 0) {
        emit('saved');
      }
      formError.value = `成功 ${succeededCount} 条，失败 ${failedMessages.length} 条：${failedMessages.join('；')}`;
    }
  } catch (error) {
    overlapConfirmOpen.value = false;
    formError.value = isApiRequestError(error) ? error.message : '保存价格规则失败，请重试';
  } finally {
    submitting.value = false;
  }
}

function handleDeleteFromDrawer(): void {
  if (!props.editingRule || submitting.value) return;
  emit('update:modelValue', false);
  emit('delete', props.editingRule);
}
</script>

<template>
  <AppDrawer
    :open="modelValue"
    :title="drawerTitle"
    :subtitle="drawerSubtitle"
    size="md"
    :busy="submitting"
    @update:open="(val) => emit('update:modelValue', val)"
  >
    <form id="price-rule-editor-form" class="space-y-5" novalidate @submit.prevent="handleFormSubmit">
      <!-- Locked Pricing Target Context -->
      <div
        v-if="target"
        class="rounded-card border border-border-subtle bg-surface-subtle px-4 py-3 space-y-1"
      >
        <div class="flex items-center gap-2">
          <StatusBadge
            :label="target.priceScope === 'COURT' ? '场地专属价' : '项目默认价'"
            :tone="target.priceScope === 'COURT' ? 'warning' : 'info'"
            :show-dot="false"
            compact
          />
          <span class="text-[13px] font-semibold text-ink">{{ target.title }}</span>
        </div>
        <p class="text-xs text-ink-muted leading-relaxed">{{ target.subtitle }}</p>
      </div>

      <AppInlineAlert v-if="formError" tone="danger" compact :description="formError" />

      <!-- Calendar Scope -->
      <div>
        <span class="mb-1.5 block text-xs font-medium text-ink">
          日期维度 <span class="text-status-danger-text">*</span>
        </span>
        <div class="grid grid-cols-2 gap-2">
          <button
            type="button"
            :aria-pressed="form.calendarScope === 'WEEKLY'"
            :class="[
              'h-9 rounded-control border text-xs font-medium transition-colors',
              form.calendarScope === 'WEEKLY'
                ? 'border-brand bg-brand-soft text-brand font-semibold'
                : 'border-border-default bg-surface text-ink-secondary hover:bg-surface-hover',
            ]"
            @click="form.calendarScope = 'WEEKLY'; clearErrors()"
          >
            常规星期
          </button>
          <button
            type="button"
            :aria-pressed="form.calendarScope === 'SPECIAL_DATE'"
            :class="[
              'h-9 rounded-control border text-xs font-medium transition-colors',
              form.calendarScope === 'SPECIAL_DATE'
                ? 'border-brand bg-brand-soft text-brand font-semibold'
                : 'border-border-default bg-surface text-ink-secondary hover:bg-surface-hover',
            ]"
            @click="form.calendarScope = 'SPECIAL_DATE'; clearErrors()"
          >
            特殊日期（节假日覆盖）
          </button>
        </div>
      </div>

      <!-- Weekday Selection (Multi-select in Create Mode, Single in Edit Mode) -->
      <div v-if="form.calendarScope === 'WEEKLY'" class="space-y-2">
        <template v-if="!isEditMode">
          <div class="flex items-center justify-between gap-2">
            <span class="text-xs font-medium text-ink">
              适用星期（可多选批量配置） <span class="text-status-danger-text">*</span>
            </span>
            <div class="flex items-center gap-1.5 text-[11px]">
              <button
                type="button"
                class="rounded px-1.5 py-0.5 text-ink-secondary hover:bg-surface-hover hover:text-brand"
                @click="selectWeekdayPreset([1, 2, 3, 4, 5])"
              >
                工作日
              </button>
              <button
                type="button"
                class="rounded px-1.5 py-0.5 text-ink-secondary hover:bg-surface-hover hover:text-brand"
                @click="selectWeekdayPreset([6, 7])"
              >
                周末
              </button>
              <button
                type="button"
                class="rounded px-1.5 py-0.5 text-ink-secondary hover:bg-surface-hover hover:text-brand"
                @click="selectWeekdayPreset([1, 2, 3, 4, 5, 6, 7])"
              >
                全周
              </button>
            </div>
          </div>
          <div class="grid grid-cols-7 gap-1.5">
            <button
              v-for="day in ALL_WEEKDAYS"
              :key="day"
              type="button"
              :aria-pressed="form.selectedWeekdays.includes(day)"
              :class="[
                'h-8 rounded-control border text-xs font-medium transition-colors',
                form.selectedWeekdays.includes(day)
                  ? 'border-brand bg-brand text-white font-semibold'
                  : 'border-border-default bg-surface text-ink-secondary hover:bg-surface-hover',
              ]"
              @click="toggleWeekday(day)"
            >
              {{ WEEKDAY_LABEL_MAP[day] }}
            </button>
          </div>
          <p v-if="fieldErrors.weekdays" class="text-xs text-status-danger-text">
            {{ fieldErrors.weekdays }}
          </p>
        </template>

        <AppSelect
          v-else
          id="pr-weekday"
          :model-value="form.weekday"
          label="适用星期"
          :options="weekdaySelectOptions"
          required
          @update:model-value="(val) => { form.weekday = Number(val); }"
        />
      </div>

      <!-- Special Business Date -->
      <AppDatePicker
        v-else
        id="pr-business-date"
        :model-value="form.businessDate"
        label="适用特殊日期"
        placeholder="请选择日期"
        :min="isEditMode ? undefined : venueToday"
        :hint="`按场馆时区 ${venueZoneId} 校验（今日：${venueToday}）`"
        :error="fieldErrors.businessDate"
        required
        @update:model-value="(val) => {
          form.businessDate = String(val || '');
          fieldErrors.businessDate = '';
        }"
      />

      <!-- Hourly Time Range -->
      <div class="space-y-2">
        <div class="grid grid-cols-2 gap-3">
          <AppSelect
            id="pr-start-time"
            :model-value="form.startTime"
            label="开始时间（整点）"
            :options="openTimeOptions"
            required
            @update:model-value="(val) => handleStartTimeChange(String(val))"
          />
          <AppSelect
            id="pr-end-time"
            :model-value="form.endTime"
            label="结束时间（整点）"
            :options="closeTimeOptions"
            required
            @update:model-value="(val) => {
              form.endTime = String(val);
              fieldErrors.time = '';
            }"
          />
        </div>
        <p v-if="fieldErrors.time" class="text-xs text-status-danger-text">
          {{ fieldErrors.time }}
        </p>
        <p v-else-if="slotCount > 0" class="text-xs text-ink-muted">
          当前区间共覆盖
          <strong class="font-semibold text-ink num-tabular">{{ slotCount }}</strong>
          个连续 60 分钟预约时间片
          <template v-if="!isEditMode && form.calendarScope === 'WEEKLY' && activeWeekdays.length > 1">
            （将同步写入 <strong class="font-semibold text-ink num-tabular">{{ activeWeekdays.length }}</strong> 天）
          </template>
        </p>
      </div>

      <!-- Unit Price Amount -->
      <div class="space-y-2">
        <AppInput
          id="pr-amount"
          v-model="form.amountText"
          label="每 60 分钟时间片单价（人民币元）"
          placeholder="例如：60 或 85.50"
          hint="支持 0.00 ~ 99999999.99 元，最多保留 2 位小数"
          :error="fieldErrors.amount"
          numeric
          required
          @update:model-value="fieldErrors.amount = ''"
        />
        <div class="flex flex-wrap items-center gap-1.5">
          <span class="text-[11px] text-ink-muted mr-1">常用单价：</span>
          <button
            v-for="preset in QUICK_PRICE_PRESETS"
            :key="preset"
            type="button"
            :class="[
              'h-6 rounded-badge border px-2 text-xs num-tabular transition-colors',
              Number(form.amountText) === preset
                ? 'border-brand bg-brand-soft text-brand font-semibold'
                : 'border-border-default bg-surface text-ink-secondary hover:bg-surface-hover',
            ]"
            @click="form.amountText = String(preset); fieldErrors.amount = ''"
          >
            ¥{{ preset }}
          </button>
        </div>
      </div>

      <!-- Live Overlap Auto-Split/Merge Warning -->
      <AppInlineAlert
        v-if="overlappingItems.length > 0"
        tone="warning"
        title="检测到同维度重叠时段（保存将自动拆分并合并相邻同价区间）"
        :description="`受影响既有区间：${overlapSummaryText}`"
      />
    </form>

    <template #footer>
      <div class="flex w-full items-center justify-between gap-3">
        <div>
          <AppButton
            v-if="isEditMode && canWrite"
            variant="ghost"
            size="sm"
            :disabled="submitting"
            @click="handleDeleteFromDrawer"
          >
            <template #icon>
              <Trash2
                class="h-3.5 w-3.5 text-status-danger-text"
                :stroke-width="1.5"
                aria-hidden="true"
              />
            </template>
            <span class="text-status-danger-text">删除规则</span>
          </AppButton>
        </div>

        <div class="flex items-center gap-2">
          <AppButton variant="ghost" :disabled="submitting" @click="handleClose">取消</AppButton>
          <AppButton
            type="submit"
            form="price-rule-editor-form"
            variant="primary"
            :loading="submitting"
          >
            {{
              isEditMode
                ? '保存修改'
                : form.calendarScope === 'WEEKLY' && activeWeekdays.length > 1
                  ? `批量保存 (${activeWeekdays.length} 天)`
                  : '确认新增'
            }}
          </AppButton>
        </div>
      </div>
    </template>
  </AppDrawer>

  <!-- Overlap Split/Merge Confirmation Modal -->
  <AppConfirmModal
    v-model:open="overlapConfirmOpen"
    title="时段重叠自动拆分确认"
    :description="`当前时段（${form.startTime}–${form.endTime}）与同维度既有价格区间存在重叠：${overlapSummaryText}`"
    impact-warning="继续保存后，系统将自动以新单价覆盖重叠区间，拆分原规则并自动合并相邻同价区间（编辑时原规则 ID 将刷新）。"
    tone="warning"
    confirm-text="确认覆盖保存"
    :busy="submitting"
    @confirm="confirmOverlapAndSave"
  />
</template>

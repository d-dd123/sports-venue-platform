<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue';
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus';
import { pricingApi } from '@/api/pricing';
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

const props = defineProps<{
  modelValue: boolean;
  venueId: string;
  target: PriceRuleEditorTarget | null;
  editingRule: PriceRuleItem | null;
  initialCalendarScope: CalendarScope;
  initialWeekday: number;
  existingRules: PriceRuleItem[];
  canWrite: boolean;
}>();

const emit = defineEmits<{
  'update:modelValue': [visible: boolean];
  saved: [];
}>();

const submitting = ref(false);
const formError = ref('');
const formRef = ref<FormInstance>();

const form = reactive<{
  calendarScope: CalendarScope;
  weekday: number;
  businessDate: string;
  startTime: string;
  endTime: string;
  amount: number;
}>({
  calendarScope: 'WEEKLY',
  weekday: 1,
  businessDate: '',
  startTime: '08:00',
  endTime: '22:00',
  amount: 60,
});

const rules: FormRules<typeof form> = {
  businessDate: [
    {
      validator: (_rule, value, callback) => {
        if (form.calendarScope === 'SPECIAL_DATE' && !value) {
          callback(new Error('请选择特殊日期'));
          return;
        }
        callback();
      },
      trigger: 'change',
    },
  ],
  amount: [
    {
      validator: (_rule, value, callback) => {
        if (typeof value !== 'number' || !Number.isFinite(value)) {
          callback(new Error('请输入合法的单价金额'));
          return;
        }
        if (value < 0 || value > 99999999.99) {
          callback(new Error('单价须在 0.00 ~ 99999999.99 元之间'));
          return;
        }
        callback();
      },
      trigger: ['change', 'blur'],
    },
  ],
};

const dialogTitle = computed(() => {
  const prefix = props.editingRule ? '编辑' : '新增';
  if (!props.target) {
    return `${prefix}价格规则`;
  }
  return props.target.priceScope === 'COURT'
    ? `${prefix}场地专属价格`
    : `${prefix}项目默认价格`;
});

const slotCount = computed(() => calculateHourlySlots(form.startTime, form.endTime));

const overlappingRules = computed(() => {
  if (!props.target || form.startTime >= form.endTime) {
    return [];
  }
  if (form.calendarScope === 'SPECIAL_DATE' && !form.businessDate) {
    return [];
  }
  const activeTarget = props.target;
  return props.existingRules.filter((item) => {
    if (props.editingRule && item.priceRuleId === props.editingRule.priceRuleId) {
      return false;
    }
    if (item.priceScope !== activeTarget.priceScope || item.calendarScope !== form.calendarScope) {
      return false;
    }
    if (activeTarget.priceScope === 'SPORT_TYPE' && item.sportType !== activeTarget.sportType) {
      return false;
    }
    if (activeTarget.priceScope === 'COURT' && item.courtId !== activeTarget.courtId) {
      return false;
    }
    if (form.calendarScope === 'WEEKLY' && item.weekday !== form.weekday) {
      return false;
    }
    if (form.calendarScope === 'SPECIAL_DATE' && item.businessDate !== form.businessDate) {
      return false;
    }
    return item.startTime < form.endTime && item.endTime > form.startTime;
  });
});

const overlapPreviewText = computed(() =>
  overlappingRules.value
    .map((item) => `${item.startTime}-${item.endTime}（${formatPriceAmount(item.amount)}）`)
    .join('、'),
);

function getCloseOptions(startTime: string): string[] {
  return HOURLY_CLOSE_OPTIONS.filter((t) => t > startTime);
}

function handleStartTimeChange(): void {
  if (form.endTime <= form.startTime) {
    const nextEnd = getCloseOptions(form.startTime)[0];
    if (nextEnd) {
      form.endTime = nextEnd;
    }
  }
}

function disablePastDates(time: Date): boolean {
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  return time.getTime() < today.getTime();
}

function initForm(): void {
  formError.value = '';
  if (props.editingRule) {
    form.calendarScope = props.editingRule.calendarScope;
    form.weekday = props.editingRule.weekday ?? 1;
    form.businessDate = props.editingRule.businessDate ?? '';
    form.startTime = props.editingRule.startTime;
    form.endTime = props.editingRule.endTime;
    form.amount = Number(props.editingRule.amount);
  } else {
    form.calendarScope = props.initialCalendarScope;
    form.weekday =
      props.initialWeekday >= 1 && props.initialWeekday <= 7 ? props.initialWeekday : 1;
    form.businessDate = '';
    form.startTime = '08:00';
    form.endTime = '22:00';
    form.amount = 60;
  }
  void nextTick(() => {
    formRef.value?.clearValidate();
  });
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) {
      initForm();
    }
  },
);

function handleClose(): void {
  if (submitting.value) {
    return;
  }
  emit('update:modelValue', false);
}

async function submitForm(): Promise<void> {
  if (submitting.value || !formRef.value || !props.canWrite || !props.target) {
    return;
  }
  formError.value = '';
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) {
    return;
  }
  if (form.startTime >= form.endTime) {
    formError.value = '结束时间必须晚于开始时间';
    return;
  }

  if (overlappingRules.value.length > 0) {
    try {
      await ElMessageBox.confirm(
        `当前设置时段（${form.startTime}-${form.endTime}）与同维度既有价格区间 ${overlapPreviewText.value} 存在重叠。继续保存将自动按新价格拆分覆盖重叠部分，并自动合并相邻同价时段，是否确认？`,
        '时段重叠自动拆分确认',
        {
          confirmButtonText: '确认覆盖保存',
          cancelButtonText: '取消',
          type: 'warning',
        },
      );
    } catch {
      return;
    }
  }

  submitting.value = true;
  try {
    const payload: PriceRuleUpsertRequest = {
      priceScope: props.target.priceScope,
      sportType: props.target.priceScope === 'SPORT_TYPE' ? props.target.sportType : undefined,
      courtId: props.target.priceScope === 'COURT' ? props.target.courtId : undefined,
      calendarScope: form.calendarScope,
      weekday: form.calendarScope === 'WEEKLY' ? form.weekday : undefined,
      businessDate: form.calendarScope === 'SPECIAL_DATE' ? form.businessDate : undefined,
      startTime: form.startTime,
      endTime: form.endTime,
      amount: Number(Number(form.amount).toFixed(2)),
    };

    if (props.editingRule) {
      await pricingApi.updatePriceRule(props.venueId, props.editingRule.priceRuleId, payload);
      ElMessage.success('价格规则已更新');
    } else {
      await pricingApi.createPriceRule(props.venueId, payload);
      ElMessage.success('价格规则已保存');
    }
    emit('update:modelValue', false);
    emit('saved');
  } catch (error) {
    formError.value = isApiRequestError(error) ? error.message : '保存价格规则失败';
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    :title="dialogTitle"
    width="490px"
    :close-on-click-modal="false"
    :close-on-press-escape="!submitting"
    :show-close="!submitting"
    destroy-on-close
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div v-if="target" class="locked-context-box" :class="{ 'is-court': target.priceScope === 'COURT' }">
      <div class="locked-context-top">
        <el-tag
          size="small"
          :type="target.priceScope === 'COURT' ? 'warning' : 'primary'"
          effect="light"
        >
          {{ target.priceScope === 'COURT' ? '场地专属价' : '项目默认价' }}
        </el-tag>
        <span class="locked-context-title">{{ target.title }}</span>
      </div>
      <div class="locked-context-subtitle">{{ target.subtitle }}</div>
    </div>

    <el-alert
      v-if="formError"
      type="error"
      :title="formError"
      show-icon
      :closable="false"
      class="dialog-alert"
    />

    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      require-asterisk-position="right"
    >
      <el-form-item label="日期维度">
        <el-radio-group v-model="form.calendarScope">
          <el-radio-button value="WEEKLY">常规星期</el-radio-button>
          <el-radio-button value="SPECIAL_DATE">特殊日期</el-radio-button>
        </el-radio-group>
      </el-form-item>

      <el-form-item v-if="form.calendarScope === 'WEEKLY'" label="适用星期">
        <el-select v-model="form.weekday" style="width: 100%">
          <el-option
            v-for="(label, day) in WEEKDAY_LABEL_MAP"
            :key="day"
            :label="`每${label}`"
            :value="Number(day)"
          />
        </el-select>
      </el-form-item>

      <el-form-item v-else label="适用特殊日期" prop="businessDate">
        <el-date-picker
          v-model="form.businessDate"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="请选择日期"
          :disabled-date="disablePastDates"
          style="width: 100%"
        />
      </el-form-item>

      <div class="two-cols">
        <el-form-item label="开始时间（整点）">
          <el-select
            v-model="form.startTime"
            style="width: 100%"
            @change="handleStartTimeChange"
          >
            <el-option
              v-for="opt in HOURLY_OPEN_OPTIONS"
              :key="opt"
              :label="opt"
              :value="opt"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="结束时间（整点）">
          <el-select v-model="form.endTime" style="width: 100%">
            <el-option
              v-for="opt in getCloseOptions(form.startTime)"
              :key="opt"
              :label="opt"
              :value="opt"
            />
          </el-select>
        </el-form-item>
      </div>

      <div v-if="slotCount > 0" class="duration-hint">
        当前共覆盖 <span class="mono-text">{{ slotCount }}</span> 个连续 60 分钟预约时间片
      </div>

      <el-form-item label="每 60 分钟时间片价格（人民币元）" prop="amount">
        <el-input-number
          v-model="form.amount"
          :min="0"
          :max="99999999.99"
          :precision="2"
          :step="10"
          controls-position="right"
          style="width: 100%"
        />
      </el-form-item>
    </el-form>

    <el-alert
      v-if="overlappingRules.length > 0"
      type="warning"
      show-icon
      :closable="false"
      :title="`与同维度既有区间 ${overlapPreviewText} 重叠，保存时将自动拆分覆盖并合并相邻同价区间`"
    />

    <template #footer>
      <div class="dialog-footer">
        <el-button :disabled="submitting" @click="handleClose">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">
          {{ editingRule ? '保存修改' : '确认新增' }}
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.locked-context-box {
  padding: 12px 14px;
  margin-bottom: 16px;
  border-radius: var(--svp-radius-md);
  background: var(--svp-primary-soft);
  border: 1px solid var(--svp-primary-border);
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.locked-context-box.is-court {
  background: var(--svp-bg-subtle);
  border-color: var(--svp-border-strong);
}

.locked-context-top {
  display: flex;
  align-items: center;
  gap: 8px;
}

.locked-context-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.locked-context-subtitle {
  font-size: 12px;
  color: var(--svp-text-secondary);
}

.dialog-alert {
  margin-bottom: 14px;
}

.two-cols {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.duration-hint {
  margin: -8px 0 14px;
  font-size: 12px;
  color: var(--svp-text-muted);
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
</style>

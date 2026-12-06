<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus';
import { Check, Delete, Edit, Plus, Refresh } from '@element-plus/icons-vue';
import { scheduleApi } from '@/api/schedule';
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

const loadingSchedules = ref(false);
const savingSchedules = ref(false);
const hasConfiguredWeekly = ref(false);
const weeklyRows = ref<EditableWeekdayRow[]>(createDefaultWeeklyRows());

const loadingSpecialDates = ref(false);
const specialDates = ref<SpecialDateRuleItem[]>([]);
const deletingDate = ref<string | null>(null);

const specialDialogVisible = ref(false);
const specialSubmitting = ref(false);
const specialEditingMode = ref(false);
const specialError = ref('');
const specialFormRef = ref<FormInstance>();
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

const specialRules: FormRules<typeof specialForm> = {
  businessDate: [{ required: true, message: '请选择日期', trigger: 'change' }],
  remark: [{ max: 120, message: '说明长度不能超过 120 个字符', trigger: 'blur' }],
};

const isForcedOffline = computed(() => props.venue.venueStatus === 'FORCED_OFFLINE');
const canWrite = computed(() => !props.readonly && !isForcedOffline.value);

function createDefaultWeeklyRows(): EditableWeekdayRow[] {
  return Array.from({ length: 7 }, (_, index) => ({
    weekday: index + 1,
    isOpen: true,
    openTime: '09:00',
    closeTime: '22:00',
  }));
}

function getCloseOptions(openTime: string): string[] {
  return HOURLY_CLOSE_OPTIONS.filter((t) => t > openTime);
}

function handleRowOpenTimeChange(row: EditableWeekdayRow): void {
  if (row.closeTime <= row.openTime) {
    const nextClose = getCloseOptions(row.openTime)[0];
    if (nextClose) {
      row.closeTime = nextClose;
    }
  }
}

function handleSpecialOpenTimeChange(): void {
  if (specialForm.closeTime <= specialForm.openTime) {
    const nextClose = getCloseOptions(specialForm.openTime)[0];
    if (nextClose) {
      specialForm.closeTime = nextClose;
    }
  }
}

function applyMondayToAll(): void {
  const monday = weeklyRows.value[0];
  if (!monday) {
    return;
  }
  weeklyRows.value = weeklyRows.value.map((row) => ({
    ...row,
    isOpen: monday.isOpen,
    openTime: monday.openTime,
    closeTime: monday.closeTime,
  }));
  ElMessage.info('已将周一营业时段复制到全周，请点击「保存整周排期」生效');
}

function disablePastDates(time: Date): boolean {
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  return time.getTime() < today.getTime();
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
      return {
        weekday,
        isOpen: true,
        openTime: '09:00',
        closeTime: '22:00',
      };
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
  try {
    const list = await scheduleApi.listVenueSchedules(props.venue.venueId);
    hasConfiguredWeekly.value = list.length === 7;
    weeklyRows.value = list.length > 0 ? mapServerSchedulesToRows(list) : createDefaultWeeklyRows();
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载常规营业排期失败');
  } finally {
    loadingSchedules.value = false;
  }
}

async function saveWeeklySchedules(): Promise<void> {
  if (!canWrite.value || savingSchedules.value) {
    return;
  }
  for (const row of weeklyRows.value) {
    if (row.isOpen && (!row.openTime || !row.closeTime || row.openTime >= row.closeTime)) {
      ElMessage.warning(`${WEEKDAY_LABEL_MAP[row.weekday]} 的结束时间必须晚于开始时间`);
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
    weeklyRows.value = mapServerSchedulesToRows(saved);
    ElMessage.success('整周常规营业排期已保存');
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '保存营业排期失败');
  } finally {
    savingSchedules.value = false;
  }
}

async function fetchSpecialDates(): Promise<void> {
  loadingSpecialDates.value = true;
  try {
    specialDates.value = await scheduleApi.listVenueSpecialDates(props.venue.venueId);
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载特殊日期规则失败');
  } finally {
    loadingSpecialDates.value = false;
  }
}

function openCreateSpecialDialog(): void {
  if (!canWrite.value) {
    return;
  }
  specialEditingMode.value = false;
  specialError.value = '';
  specialForm.businessDate = '';
  specialForm.isOpen = false;
  specialForm.openTime = '09:00';
  specialForm.closeTime = '22:00';
  specialForm.remark = '';
  specialDialogVisible.value = true;
  specialFormRef.value?.clearValidate();
}

function openEditSpecialDialog(row: SpecialDateRuleItem): void {
  if (!canWrite.value) {
    return;
  }
  specialEditingMode.value = true;
  specialError.value = '';
  specialForm.businessDate = row.businessDate;
  specialForm.isOpen = row.isOpen;
  specialForm.openTime = row.openTime || '09:00';
  specialForm.closeTime = row.closeTime || '22:00';
  specialForm.remark = row.remark || '';
  specialDialogVisible.value = true;
  specialFormRef.value?.clearValidate();
}

async function submitSpecialDate(): Promise<void> {
  if (specialSubmitting.value || !specialFormRef.value || !canWrite.value) {
    return;
  }
  specialError.value = '';
  const valid = await specialFormRef.value.validate().catch(() => false);
  if (!valid) {
    return;
  }
  if (
    specialForm.isOpen &&
    (!specialForm.openTime || !specialForm.closeTime || specialForm.openTime >= specialForm.closeTime)
  ) {
    specialError.value = '营业结束时间必须晚于开始时间';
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
    ElMessage.success('特殊日期规则已保存');
    specialDialogVisible.value = false;
    await fetchSpecialDates();
  } catch (error) {
    specialError.value = isApiRequestError(error) ? error.message : '保存特殊日期规则失败';
  } finally {
    specialSubmitting.value = false;
  }
}

async function handleDeleteSpecialDate(row: SpecialDateRuleItem): Promise<void> {
  if (!canWrite.value) {
    return;
  }
  try {
    await ElMessageBox.confirm(
      `确认删除 ${row.businessDate} 的特殊营业规则吗？删除后该日期将恢复按常规星期排期生效。`,
      '确认删除',
      {
        confirmButtonText: '确认删除',
        cancelButtonText: '取消',
        type: 'warning',
      },
    );
  } catch {
    return;
  }

  deletingDate.value = row.businessDate;
  try {
    await scheduleApi.deleteSpecialDateRule(props.venue.venueId, row.businessDate);
    ElMessage.success('已删除该特殊日期规则');
    await fetchSpecialDates();
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '删除特殊日期规则失败');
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
</script>

<template>
  <div class="schedule-panel-wrap">
    <section class="svp-surface-card schedule-section">
      <div class="section-header">
        <div>
          <h2 class="section-title">常规星期营业排期</h2>
          <p class="section-subtitle">
            按整点小时配置营业时段，当前场馆时区：
            <span class="mono-text">{{ venue.zoneId }}</span>
          </p>
        </div>

        <div class="section-actions">
          <el-button :loading="loadingSchedules" :icon="Refresh" @click="fetchSchedules">
            刷新
          </el-button>
          <template v-if="!readonly">
            <el-button :disabled="!canWrite" @click="applyMondayToAll">
              周一配置同步全周
            </el-button>
            <el-button
              type="primary"
              :icon="Check"
              :loading="savingSchedules"
              :disabled="!canWrite"
              @click="saveWeeklySchedules"
            >
              保存整周排期
            </el-button>
          </template>
        </div>
      </div>

      <el-alert
        v-if="!loadingSchedules && !hasConfiguredWeekly"
        type="warning"
        :closable="false"
        show-icon
        :title="
          readonly
            ? '该场馆尚未保存常规营业排期（以下为默认预览模板，未实际入库）'
            : '该场馆尚未保存常规营业排期，请确认下方各天营业时段后点击「保存整周排期」'
        "
      />

      <div v-loading="loadingSchedules" class="weekly-grid">
        <div
          v-for="row in weeklyRows"
          :key="row.weekday"
          class="weekday-row"
          :class="{ 'is-rest': !row.isOpen }"
        >
          <div class="weekday-label">{{ WEEKDAY_LABEL_MAP[row.weekday] }}</div>

          <div class="weekday-status">
            <el-switch
              v-if="canWrite"
              v-model="row.isOpen"
              active-text="营业"
              inactive-text="休息"
            />
            <el-tag v-else size="small" :type="row.isOpen ? 'success' : 'info'" effect="light">
              {{ row.isOpen ? '营业' : '休息' }}
            </el-tag>
          </div>

          <div class="weekday-times">
            <template v-if="row.isOpen">
              <template v-if="canWrite">
                <el-select
                  v-model="row.openTime"
                  style="width: 108px"
                  @change="handleRowOpenTimeChange(row)"
                >
                  <el-option
                    v-for="opt in HOURLY_OPEN_OPTIONS"
                    :key="opt"
                    :label="opt"
                    :value="opt"
                  />
                </el-select>
                <span class="time-sep">至</span>
                <el-select v-model="row.closeTime" style="width: 108px">
                  <el-option
                    v-for="opt in getCloseOptions(row.openTime)"
                    :key="opt"
                    :label="opt"
                    :value="opt"
                  />
                </el-select>
              </template>
              <span v-else class="readonly-time mono-text">
                {{ row.openTime }} - {{ row.closeTime }}
              </span>
            </template>
            <span v-else class="rest-text">当日休息，不开放预约</span>
          </div>

          <div class="weekday-slots">
            <span v-if="row.isOpen" class="slots-badge">
              {{ calculateHourlySlots(row.openTime, row.closeTime) }} 个时段
            </span>
          </div>
        </div>
      </div>
    </section>

    <section class="svp-surface-card schedule-section">
      <div class="section-header">
        <div>
          <h2 class="section-title">特殊日期规则</h2>
          <p class="section-subtitle">
            针对节假日延长营业或临时闭馆单独覆盖生效，优先级高于常规星期排期
          </p>
        </div>

        <div class="section-actions">
          <el-button :loading="loadingSpecialDates" :icon="Refresh" @click="fetchSpecialDates">
            刷新
          </el-button>
          <el-button
            v-if="!readonly"
            type="primary"
            :icon="Plus"
            :disabled="!canWrite"
            @click="openCreateSpecialDialog"
          >
            新增特殊日期
          </el-button>
        </div>
      </div>

      <el-table v-loading="loadingSpecialDates" :data="specialDates" stripe style="width: 100%">
        <el-table-column label="日期" width="175">
          <template #default="{ row }">
            <div class="date-cell">
              <span class="mono-text">{{ row.businessDate }}</span>
              <span class="date-weekday">{{ formatDateWeekday(row.businessDate) }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.isOpen ? 'success' : 'danger'" effect="light">
              {{ row.isOpen ? '特殊营业' : '临时闭馆' }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="营业时段" width="160">
          <template #default="{ row }">
            <span v-if="row.isOpen" class="mono-text">
              {{ row.openTime }} - {{ row.closeTime }}
            </span>
            <span v-else class="rest-text">全天闭馆</span>
          </template>
        </el-table-column>

        <el-table-column label="说明" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <span>{{ row.remark || '-' }}</span>
          </template>
        </el-table-column>

        <el-table-column v-if="!readonly" label="操作" width="130" align="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button
                link
                type="primary"
                :icon="Edit"
                :disabled="!canWrite"
                @click="openEditSpecialDialog(row as SpecialDateRuleItem)"
              >
                编辑
              </el-button>
              <el-button
                link
                type="danger"
                :icon="Delete"
                :disabled="!canWrite"
                :loading="deletingDate === row.businessDate"
                @click="handleDeleteSpecialDate(row as SpecialDateRuleItem)"
              >
                删除
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty description="暂未设置特殊日期营业或闭馆规则" />
        </template>
      </el-table>
    </section>

    <el-dialog
      v-model="specialDialogVisible"
      :title="specialEditingMode ? '编辑特殊日期规则' : '新增特殊日期规则'"
      width="440px"
      :close-on-click-modal="false"
      :close-on-press-escape="!specialSubmitting"
      :show-close="!specialSubmitting"
      destroy-on-close
    >
      <el-alert
        v-if="specialError"
        type="error"
        :title="specialError"
        show-icon
        :closable="false"
        class="dialog-alert"
      />

      <el-form
        ref="specialFormRef"
        :model="specialForm"
        :rules="specialRules"
        label-position="top"
        require-asterisk-position="right"
      >
        <el-form-item label="适用日期" prop="businessDate">
          <el-date-picker
            v-model="specialForm.businessDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="请选择日期"
            :disabled="specialEditingMode"
            :disabled-date="disablePastDates"
            style="width: 100%"
          />
        </el-form-item>

        <el-form-item label="当天状态">
          <el-radio-group v-model="specialForm.isOpen">
            <el-radio-button :value="false">临时闭馆</el-radio-button>
            <el-radio-button :value="true">特殊营业</el-radio-button>
          </el-radio-group>
        </el-form-item>

        <div v-if="specialForm.isOpen" class="special-times-row">
          <el-form-item label="开始时间（整点）" class="time-col">
            <el-select
              v-model="specialForm.openTime"
              style="width: 100%"
              @change="handleSpecialOpenTimeChange"
            >
              <el-option
                v-for="opt in HOURLY_OPEN_OPTIONS"
                :key="opt"
                :label="opt"
                :value="opt"
              />
            </el-select>
          </el-form-item>

          <el-form-item label="结束时间（整点）" class="time-col">
            <el-select v-model="specialForm.closeTime" style="width: 100%">
              <el-option
                v-for="opt in getCloseOptions(specialForm.openTime)"
                :key="opt"
                :label="opt"
                :value="opt"
              />
            </el-select>
          </el-form-item>
        </div>

        <el-form-item label="备注说明（选填）" prop="remark">
          <el-input
            v-model="specialForm.remark"
            maxlength="120"
            show-word-limit
            placeholder="例如：春节闭馆、节假日延长营业"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="specialSubmitting" @click="specialDialogVisible = false">
            取消
          </el-button>
          <el-button type="primary" :loading="specialSubmitting" @click="submitSpecialDate">
            保存规则
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.schedule-panel-wrap {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.schedule-section {
  padding: 20px 24px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.section-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.section-subtitle {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--svp-text-muted);
}

.section-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.weekly-grid {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.weekday-row {
  display: grid;
  grid-template-columns: 72px 136px 1fr 120px;
  align-items: center;
  gap: 16px;
  padding: 12px 16px;
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-card);
}

.weekday-row.is-rest {
  background: var(--svp-bg-subtle);
}

.weekday-label {
  font-weight: 600;
  font-size: 14px;
  color: var(--svp-text-primary);
}

.weekday-times {
  display: flex;
  align-items: center;
  gap: 8px;
}

.time-sep {
  font-size: 13px;
  color: var(--svp-text-muted);
}

.readonly-time {
  font-size: 13px;
  color: var(--svp-text-primary);
}

.rest-text {
  font-size: 13px;
  color: var(--svp-text-muted);
}

.weekday-slots {
  text-align: right;
}

.slots-badge {
  font-size: 12px;
  padding: 4px 8px;
  border-radius: var(--svp-radius-sm);
  background: var(--svp-bg-subtle);
  color: var(--svp-text-secondary);
}

.date-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.date-weekday {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.row-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
}

.special-times-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.dialog-alert {
  margin-bottom: 16px;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

@media (max-width: 720px) {
  .weekday-row {
    grid-template-columns: 1fr;
    gap: 8px;
  }

  .weekday-slots {
    text-align: left;
  }
}
</style>

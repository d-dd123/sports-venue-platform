<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { Delete, Edit, Plus } from '@element-plus/icons-vue';
import {
  formatBusinessDateWeekday,
  formatPriceAmount,
  type CalendarScope,
  type PriceRuleItem,
  type PriceScope,
} from '@/types/pricing';
import { WEEKDAY_LABEL_MAP, calculateHourlySlots } from '@/types/schedule';

const props = defineProps<{
  scopeLabel: string;
  priceScope: PriceScope;
  weeklyRules: PriceRuleItem[];
  specialDateRules: PriceRuleItem[];
  loading: boolean;
  readonly: boolean;
  canWrite: boolean;
  deletingId: string | null;
}>();

const emit = defineEmits<{
  create: [options: { calendarScope: CalendarScope; weekday?: number }];
  edit: [rule: PriceRuleItem];
  delete: [rule: PriceRuleItem];
}>();

const activeWeekday = ref<number | 'ALL'>('ALL');

watch(
  [() => props.scopeLabel, () => props.priceScope],
  () => {
    activeWeekday.value = 'ALL';
  },
);

const weekdayCounts = computed<Record<number, number>>(() => {
  const counts: Record<number, number> = { 1: 0, 2: 0, 3: 0, 4: 0, 5: 0, 6: 0, 7: 0 };
  for (const rule of props.weeklyRules) {
    if (typeof rule.weekday === 'number' && counts[rule.weekday] !== undefined) {
      counts[rule.weekday] = (counts[rule.weekday] ?? 0) + 1;
    }
  }
  return counts;
});

const weekdayPills = computed(() =>
  [1, 2, 3, 4, 5, 6, 7].map((day) => ({
    day,
    label: WEEKDAY_LABEL_MAP[day] ?? `周${day}`,
    count: weekdayCounts.value[day] ?? 0,
  })),
);

const sortedWeeklyRules = computed(() =>
  [...props.weeklyRules].sort((a, b) => {
    const dayDiff = (a.weekday ?? 0) - (b.weekday ?? 0);
    if (dayDiff !== 0) {
      return dayDiff;
    }
    return a.startTime.localeCompare(b.startTime);
  }),
);

const filteredWeeklyRules = computed(() => {
  if (activeWeekday.value === 'ALL') {
    return sortedWeeklyRules.value;
  }
  return sortedWeeklyRules.value.filter((item) => item.weekday === activeWeekday.value);
});

const sortedSpecialDateRules = computed(() =>
  [...props.specialDateRules].sort((a, b) => {
    const dateDiff = (a.businessDate ?? '').localeCompare(b.businessDate ?? '');
    if (dateDiff !== 0) {
      return dateDiff;
    }
    return a.startTime.localeCompare(b.startTime);
  }),
);

const isCourtScope = computed(() => props.priceScope === 'COURT');

const weeklySectionTitle = computed(() =>
  isCourtScope.value ? '常规星期专属价' : '常规星期价格',
);

const weeklySectionSubtitle = computed(() =>
  isCourtScope.value
    ? '按周一至周日配置该场地专属分时单价，未配置时段自动沿用项目默认价；同星期重叠时段保存时自动拆分覆盖'
    : '按周一至周日配置项目默认分时单价，同星期重叠时段保存时自动拆分覆盖并合并相邻同价区间',
);

const weeklyAddButtonText = computed(() => {
  const base = isCourtScope.value ? '新增常规专属价' : '新增常规价格';
  if (activeWeekday.value === 'ALL') {
    return base;
  }
  return `${base}（每${WEEKDAY_LABEL_MAP[activeWeekday.value] ?? ''}）`;
});

const specialSectionTitle = computed(() =>
  isCourtScope.value ? '特殊日期专属价' : '特殊日期价格',
);

const specialSectionSubtitle = computed(() =>
  isCourtScope.value
    ? '针对节假日或特定营业日覆盖该场地单价（优先级高于常规星期与项目默认价）；仅支持今日及未来日期'
    : '针对节假日或活动日配置项目分时单价（优先级高于常规星期价格）；仅支持今日及未来日期',
);

const specialAddButtonText = computed(() =>
  isCourtScope.value ? '新增特殊日期专属价' : '新增特殊日期价格',
);

const weeklyEmptyDescription = computed(() => {
  if (activeWeekday.value === 'ALL') {
    return isCourtScope.value
      ? `「${props.scopeLabel}」暂未配置常规星期专属价，当前将沿用所属项目默认价`
      : `「${props.scopeLabel}」暂未配置常规星期价格`;
  }
  const dayLabel = WEEKDAY_LABEL_MAP[activeWeekday.value] ?? '';
  return `「${props.scopeLabel}」每${dayLabel}暂未配置价格规则`;
});

function formatRuleWeekdayLabel(rule: PriceRuleItem): string {
  if (!rule.weekday) {
    return '-';
  }
  return `每${WEEKDAY_LABEL_MAP[rule.weekday] ?? `星期${rule.weekday}`}`;
}

function handleCreateWeekly(): void {
  emit('create', {
    calendarScope: 'WEEKLY',
    weekday: activeWeekday.value === 'ALL' ? 1 : activeWeekday.value,
  });
}

function handleCreateSpecialDate(): void {
  emit('create', {
    calendarScope: 'SPECIAL_DATE',
  });
}
</script>

<template>
  <div class="detail-sections">
    <section class="svp-surface-card detail-card">
      <div class="section-header">
        <div class="section-heading">
          <div class="title-row">
            <h3 class="section-title">{{ weeklySectionTitle }}</h3>
            <el-tag size="small" :type="weeklyRules.length > 0 ? 'primary' : 'info'" effect="plain">
              {{ weeklyRules.length }} 条规则
            </el-tag>
          </div>
          <p class="section-subtitle">{{ weeklySectionSubtitle }}</p>
        </div>

        <el-button
          v-if="!readonly"
          type="primary"
          plain
          :icon="Plus"
          :disabled="!canWrite"
          @click="handleCreateWeekly"
        >
          {{ weeklyAddButtonText }}
        </el-button>
      </div>

      <div class="weekday-pills">
        <button
          type="button"
          class="filter-pill"
          :class="{ 'is-active': activeWeekday === 'ALL' }"
          @click="activeWeekday = 'ALL'"
        >
          <span>全部星期</span>
          <span class="pill-count">{{ weeklyRules.length }}</span>
        </button>
        <button
          v-for="pill in weekdayPills"
          :key="pill.day"
          type="button"
          class="filter-pill"
          :class="{
            'is-active': activeWeekday === pill.day,
            'is-unconfigured': pill.count === 0 && activeWeekday !== pill.day,
          }"
          @click="activeWeekday = pill.day"
        >
          <span>{{ pill.label }}</span>
          <span class="pill-count">{{ pill.count }}</span>
        </button>
      </div>

      <div v-loading="loading" class="table-wrap">
        <el-empty
          v-if="!loading && filteredWeeklyRules.length === 0"
          :image-size="68"
          :description="weeklyEmptyDescription"
        >
          <el-button
            v-if="!readonly && canWrite"
            type="primary"
            plain
            :icon="Plus"
            @click="handleCreateWeekly"
          >
            {{ weeklyAddButtonText }}
          </el-button>
        </el-empty>

        <el-table v-else :data="filteredWeeklyRules" stripe style="width: 100%">
          <el-table-column label="适用星期" width="135">
            <template #default="{ row }">
              <el-tag size="small" type="info" effect="plain">
                {{ formatRuleWeekdayLabel(row as PriceRuleItem) }}
              </el-tag>
            </template>
          </el-table-column>

          <el-table-column label="适用时段" min-width="210">
            <template #default="{ row }">
              <div class="time-cell">
                <span class="mono-text">
                  {{ (row as PriceRuleItem).startTime }} - {{ (row as PriceRuleItem).endTime }}
                </span>
                <span class="slots-tip">
                  （{{
                    calculateHourlySlots(
                      (row as PriceRuleItem).startTime,
                      (row as PriceRuleItem).endTime,
                    )
                  }}
                  小时）
                </span>
              </div>
            </template>
          </el-table-column>

          <el-table-column label="单价（每 60 分钟）" width="175">
            <template #default="{ row }">
              <span class="price-text mono-text">
                {{ formatPriceAmount((row as PriceRuleItem).amount) }}
              </span>
            </template>
          </el-table-column>

          <el-table-column v-if="!readonly" label="操作" width="140" align="right">
            <template #default="{ row }">
              <div class="row-actions">
                <el-button
                  link
                  type="primary"
                  :icon="Edit"
                  :disabled="!canWrite"
                  @click="emit('edit', row as PriceRuleItem)"
                >
                  编辑
                </el-button>
                <el-button
                  link
                  type="danger"
                  :icon="Delete"
                  :disabled="!canWrite"
                  :loading="deletingId === (row as PriceRuleItem).priceRuleId"
                  @click="emit('delete', row as PriceRuleItem)"
                >
                  删除
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </section>

    <section class="svp-surface-card detail-card">
      <div class="section-header">
        <div class="section-heading">
          <div class="title-row">
            <h3 class="section-title">{{ specialSectionTitle }}</h3>
            <el-tag
              size="small"
              :type="specialDateRules.length > 0 ? 'warning' : 'info'"
              effect="plain"
            >
              {{ specialDateRules.length }} 条规则
            </el-tag>
          </div>
          <p class="section-subtitle">{{ specialSectionSubtitle }}</p>
        </div>

        <el-button
          v-if="!readonly"
          type="primary"
          plain
          :icon="Plus"
          :disabled="!canWrite"
          @click="handleCreateSpecialDate"
        >
          {{ specialAddButtonText }}
        </el-button>
      </div>

      <div v-loading="loading" class="table-wrap">
        <el-empty
          v-if="!loading && sortedSpecialDateRules.length === 0"
          :image-size="68"
          :description="`「${scopeLabel}」暂未配置特殊日期价格，将按常规星期价格生效`"
        >
          <el-button
            v-if="!readonly && canWrite"
            type="primary"
            plain
            :icon="Plus"
            @click="handleCreateSpecialDate"
          >
            {{ specialAddButtonText }}
          </el-button>
        </el-empty>

        <el-table v-else :data="sortedSpecialDateRules" stripe style="width: 100%">
          <el-table-column label="适用日期" width="215">
            <template #default="{ row }">
              <div class="date-cell">
                <span class="mono-text date-value">
                  {{ (row as PriceRuleItem).businessDate || '-' }}
                </span>
                <el-tag
                  v-if="formatBusinessDateWeekday((row as PriceRuleItem).businessDate)"
                  size="small"
                  type="danger"
                  effect="plain"
                >
                  {{ formatBusinessDateWeekday((row as PriceRuleItem).businessDate) }}
                </el-tag>
              </div>
            </template>
          </el-table-column>

          <el-table-column label="适用时段" min-width="210">
            <template #default="{ row }">
              <div class="time-cell">
                <span class="mono-text">
                  {{ (row as PriceRuleItem).startTime }} - {{ (row as PriceRuleItem).endTime }}
                </span>
                <span class="slots-tip">
                  （{{
                    calculateHourlySlots(
                      (row as PriceRuleItem).startTime,
                      (row as PriceRuleItem).endTime,
                    )
                  }}
                  小时）
                </span>
              </div>
            </template>
          </el-table-column>

          <el-table-column label="单价（每 60 分钟）" width="175">
            <template #default="{ row }">
              <span class="price-text mono-text">
                {{ formatPriceAmount((row as PriceRuleItem).amount) }}
              </span>
            </template>
          </el-table-column>

          <el-table-column v-if="!readonly" label="操作" width="140" align="right">
            <template #default="{ row }">
              <div class="row-actions">
                <el-button
                  link
                  type="primary"
                  :icon="Edit"
                  :disabled="!canWrite"
                  @click="emit('edit', row as PriceRuleItem)"
                >
                  编辑
                </el-button>
                <el-button
                  link
                  type="danger"
                  :icon="Delete"
                  :disabled="!canWrite"
                  :loading="deletingId === (row as PriceRuleItem).priceRuleId"
                  @click="emit('delete', row as PriceRuleItem)"
                >
                  删除
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </section>
  </div>
</template>

<style scoped>
.detail-sections {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.detail-card {
  padding: 20px 24px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.section-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.section-heading {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.title-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.section-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.section-subtitle {
  margin: 0;
  font-size: 12px;
  color: var(--svp-text-muted);
}

.weekday-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--svp-border);
}

.filter-pill {
  border: 1px solid var(--svp-border);
  background: var(--svp-bg-page);
  color: var(--svp-text-secondary);
  border-radius: var(--svp-radius-md);
  height: 32px;
  padding: 0 12px;
  font-size: 12px;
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

.filter-pill:hover {
  border-color: var(--svp-border-strong);
  color: var(--svp-ink);
}

.filter-pill.is-unconfigured {
  border-style: dashed;
  color: var(--svp-text-muted);
}

.filter-pill.is-active {
  background: var(--svp-primary);
  border-color: var(--svp-primary);
  color: var(--svp-text-inverse);
  font-weight: 600;
}

.pill-count {
  font-size: 12px;
  opacity: 0.85;
}

.table-wrap {
  min-height: 96px;
}

.date-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.date-value {
  font-weight: 500;
  color: var(--svp-text-primary);
}

.time-cell {
  display: flex;
  align-items: center;
}

.slots-tip {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.price-text {
  font-weight: 600;
  color: var(--svp-primary);
}

.row-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
}
</style>

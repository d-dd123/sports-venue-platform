<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { ArrowLeft, ArrowRight, Plus, Refresh } from '@element-plus/icons-vue';
import { pricingApi } from '@/api/pricing';
import PriceRuleDetailSections from '@/components/pricing/PriceRuleDetailSections.vue';
import PriceRuleEditorDialog from '@/components/pricing/PriceRuleEditorDialog.vue';
import { isApiRequestError } from '@/types/api';
import { formatCourtDisplayName, type CourtSummary } from '@/types/court';
import {
  formatPriceRange,
  summarizePriceRules,
  type CalendarScope,
  type PriceRuleEditorTarget,
  type PriceRuleItem,
  type PriceRuleSummary,
} from '@/types/pricing';
import { WEEKDAY_LABEL_MAP } from '@/types/schedule';
import { SPORT_TYPE_LABEL_MAP, type SportType, type VenueSummary } from '@/types/venue';

type PanelViewMode = 'overview' | 'sport' | 'court';
type CourtConfigFilter = 'ALL' | 'CONFIGURED' | 'UNCONFIGURED';

interface SportPricingCardItem {
  sportType: SportType;
  label: string;
  rules: PriceRuleItem[];
  summary: PriceRuleSummary;
  courtCount: number;
  activeCourtCount: number;
}

interface CourtPricingCardItem {
  court: CourtSummary;
  displayName: string;
  sportLabel: string;
  rules: PriceRuleItem[];
  summary: PriceRuleSummary;
  parentSportSummary: PriceRuleSummary;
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

const loading = ref(false);
const allRules = ref<PriceRuleItem[]>([]);
const deletingId = ref<string | null>(null);

const viewMode = ref<PanelViewMode>('overview');
const selectedSportType = ref<SportType | null>(null);
const selectedCourtId = ref<string | null>(null);

const courtSportFilter = ref<SportType | 'ALL'>('ALL');
const courtConfigFilter = ref<CourtConfigFilter>('ALL');

const editorVisible = ref(false);
const editingRule = ref<PriceRuleItem | null>(null);
const initialCalendarScope = ref<CalendarScope>('WEEKLY');
const initialWeekday = ref<number>(1);

const isForcedOffline = computed(() => props.venue.venueStatus === 'FORCED_OFFLINE');
const canWrite = computed(() => !props.readonly && !isForcedOffline.value);

const courtMap = computed(() => {
  const map = new Map<string, CourtSummary>();
  for (const court of props.courts) {
    map.set(court.courtId, court);
  }
  return map;
});

const sportCards = computed<SportPricingCardItem[]>(() =>
  props.venue.sportTypes.map((sportType) => {
    const rules = allRules.value.filter(
      (rule) => rule.priceScope === 'SPORT_TYPE' && rule.sportType === sportType,
    );
    const matchingCourts = props.courts.filter((court) => court.sportType === sportType);
    return {
      sportType,
      label: SPORT_TYPE_LABEL_MAP[sportType] ?? sportType,
      rules,
      summary: summarizePriceRules(rules),
      courtCount: matchingCourts.length,
      activeCourtCount: matchingCourts.filter((c) => c.courtStatus === 'ACTIVE').length,
    };
  }),
);

const sportSummaryMap = computed(() => {
  const map = new Map<SportType, PriceRuleSummary>();
  for (const card of sportCards.value) {
    map.set(card.sportType, card.summary);
  }
  return map;
});

const configuredSportCount = computed(
  () => sportCards.value.filter((card) => card.summary.configured).length,
);

const courtCards = computed<CourtPricingCardItem[]>(() =>
  props.courts.map((court) => {
    const rules = allRules.value.filter(
      (rule) => rule.priceScope === 'COURT' && rule.courtId === court.courtId,
    );
    const parentSportSummary =
      sportSummaryMap.value.get(court.sportType) ?? summarizePriceRules([]);
    return {
      court,
      displayName: formatCourtDisplayName(court.sportType, court.courtCode),
      sportLabel: SPORT_TYPE_LABEL_MAP[court.sportType] ?? court.sportType,
      rules,
      summary: summarizePriceRules(rules),
      parentSportSummary,
    };
  }),
);

const configuredCourtCount = computed(
  () => courtCards.value.filter((card) => card.summary.configured).length,
);

const filteredCourtCards = computed(() =>
  courtCards.value.filter((card) => {
    if (courtSportFilter.value !== 'ALL' && card.court.sportType !== courtSportFilter.value) {
      return false;
    }
    if (courtConfigFilter.value === 'CONFIGURED' && !card.summary.configured) {
      return false;
    }
    if (courtConfigFilter.value === 'UNCONFIGURED' && card.summary.configured) {
      return false;
    }
    return true;
  }),
);

const activeSportCard = computed<SportPricingCardItem | null>(() => {
  if (viewMode.value !== 'sport' || !selectedSportType.value) {
    return null;
  }
  return sportCards.value.find((card) => card.sportType === selectedSportType.value) ?? null;
});

const activeCourtCard = computed<CourtPricingCardItem | null>(() => {
  if (viewMode.value !== 'court' || !selectedCourtId.value) {
    return null;
  }
  return courtCards.value.find((card) => card.court.courtId === selectedCourtId.value) ?? null;
});

const activeWeeklyRules = computed<PriceRuleItem[]>(() => {
  if (activeSportCard.value) {
    return activeSportCard.value.rules.filter((rule) => rule.calendarScope === 'WEEKLY');
  }
  if (activeCourtCard.value) {
    return activeCourtCard.value.rules.filter((rule) => rule.calendarScope === 'WEEKLY');
  }
  return [];
});

const activeSpecialDateRules = computed<PriceRuleItem[]>(() => {
  if (activeSportCard.value) {
    return activeSportCard.value.rules.filter((rule) => rule.calendarScope === 'SPECIAL_DATE');
  }
  if (activeCourtCard.value) {
    return activeCourtCard.value.rules.filter((rule) => rule.calendarScope === 'SPECIAL_DATE');
  }
  return [];
});

const editorTarget = computed<PriceRuleEditorTarget | null>(() => {
  if (activeSportCard.value) {
    return {
      priceScope: 'SPORT_TYPE',
      sportType: activeSportCard.value.sportType,
      title: activeSportCard.value.label,
      subtitle: '项目默认价 · 新增或编辑将自动关联当前运动项目，无需重复选择',
    };
  }
  if (activeCourtCard.value) {
    return {
      priceScope: 'COURT',
      courtId: activeCourtCard.value.court.courtId,
      sportType: activeCourtCard.value.court.sportType,
      title: activeCourtCard.value.displayName,
      subtitle: `场地专属价 · 所属项目：${activeCourtCard.value.sportLabel}（保存自动关联当前场地）`,
    };
  }
  return null;
});

function enterSportDetail(sportType: SportType): void {
  selectedSportType.value = sportType;
  selectedCourtId.value = null;
  viewMode.value = 'sport';
}

function enterCourtDetail(courtId: string): void {
  selectedCourtId.value = courtId;
  selectedSportType.value = null;
  viewMode.value = 'court';
}

function backToOverview(): void {
  viewMode.value = 'overview';
  selectedSportType.value = null;
  selectedCourtId.value = null;
}

function openCreateDialog(options?: { calendarScope: CalendarScope; weekday?: number }): void {
  if (!canWrite.value || !editorTarget.value) {
    return;
  }
  editingRule.value = null;
  initialCalendarScope.value = options?.calendarScope ?? 'WEEKLY';
  initialWeekday.value =
    options?.weekday && options.weekday >= 1 && options.weekday <= 7 ? options.weekday : 1;
  editorVisible.value = true;
}

function openEditDialog(rule: PriceRuleItem): void {
  if (!canWrite.value || !editorTarget.value) {
    return;
  }
  editingRule.value = rule;
  initialCalendarScope.value = rule.calendarScope;
  initialWeekday.value = rule.weekday ?? 1;
  editorVisible.value = true;
}

function formatRuleTargetText(rule: PriceRuleItem): string {
  if (rule.priceScope === 'SPORT_TYPE') {
    const label = rule.sportType ? (SPORT_TYPE_LABEL_MAP[rule.sportType] ?? rule.sportType) : '-';
    return `${label} · 默认价`;
  }
  const court = rule.courtId ? courtMap.value.get(rule.courtId) : undefined;
  if (!court) {
    return `场地 ${rule.courtId || '-'} · 专属价`;
  }
  return `${formatCourtDisplayName(court.sportType, court.courtCode)} · 专属价`;
}

function formatRuleCalendarText(rule: PriceRuleItem): string {
  if (rule.calendarScope === 'WEEKLY') {
    const dayLabel = rule.weekday ? (WEEKDAY_LABEL_MAP[rule.weekday] ?? `星期${rule.weekday}`) : '-';
    return `每${dayLabel}`;
  }
  return `${rule.businessDate || '-'}（特殊日期）`;
}

async function fetchRules(): Promise<void> {
  loading.value = true;
  try {
    allRules.value = await pricingApi.listVenuePriceRules(props.venue.venueId);
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载价格规则失败');
  } finally {
    loading.value = false;
  }
}

async function handleDelete(rule: PriceRuleItem): Promise<void> {
  if (!canWrite.value) {
    return;
  }
  try {
    await ElMessageBox.confirm(
      `确认删除「${formatRuleTargetText(rule)} · ${formatRuleCalendarText(rule)} ${rule.startTime}-${rule.endTime}」的价格规则吗？删除后不影响已生成的历史订单费用。`,
      '确认删除价格规则',
      {
        confirmButtonText: '确认删除',
        cancelButtonText: '取消',
        type: 'warning',
      },
    );
  } catch {
    return;
  }

  deletingId.value = rule.priceRuleId;
  try {
    await pricingApi.deletePriceRule(props.venue.venueId, rule.priceRuleId);
    ElMessage.success('价格规则已删除');
    await fetchRules();
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '删除价格规则失败');
  } finally {
    deletingId.value = null;
  }
}

watch(
  () => props.venue.venueId,
  () => {
    backToOverview();
    courtSportFilter.value = 'ALL';
    courtConfigFilter.value = 'ALL';
    void fetchRules();
  },
);

watch(
  () => props.venue.sportTypes,
  (sports) => {
    if (viewMode.value === 'sport' && selectedSportType.value && !sports.includes(selectedSportType.value)) {
      backToOverview();
    }
    if (courtSportFilter.value !== 'ALL' && !sports.includes(courtSportFilter.value)) {
      courtSportFilter.value = 'ALL';
    }
  },
  { deep: true },
);

watch(
  () => props.courts,
  (courts) => {
    if (
      viewMode.value === 'court' &&
      selectedCourtId.value &&
      !courts.some((court) => court.courtId === selectedCourtId.value)
    ) {
      backToOverview();
    }
  },
  { deep: true },
);

onMounted(() => {
  void fetchRules();
});
</script>

<template>
  <div class="pricing-panel-wrap">
    <!-- 一级总览：运动项目默认价 + 场地专属价 -->
    <template v-if="viewMode === 'overview'">
      <section v-loading="loading" class="svp-surface-card pricing-overview-card">
        <div class="section-header">
          <div>
            <div class="title-row">
              <h2 class="section-title">运动项目默认价格</h2>
              <el-tag
                size="small"
                :type="configuredSportCount === sportCards.length && sportCards.length > 0 ? 'success' : 'primary'"
                effect="light"
              >
                已配置 {{ configuredSportCount }} / {{ sportCards.length }} 项
              </el-tag>
            </div>
            <p class="section-subtitle">
              按场馆已开通的运动类型配置分时默认价；点击任意项目进入「常规星期价格」与「特殊日期价格」管理
            </p>
          </div>

          <div class="section-actions">
            <el-button :loading="loading" :icon="Refresh" @click="fetchRules">刷新</el-button>
          </div>
        </div>

        <el-empty
          v-if="sportCards.length === 0"
          :image-size="72"
          description="当前场馆尚未开通任何运动类型，请先在场馆信息中配置经营项目"
        />

        <div v-else class="sport-cards-grid">
          <article
            v-for="card in sportCards"
            :key="card.sportType"
            class="entry-card sport-entry-card"
            :class="{
              'is-configured': card.summary.configured,
              'is-unconfigured': !card.summary.configured,
            }"
            role="button"
            tabindex="0"
            @click="enterSportDetail(card.sportType)"
            @keydown.enter.prevent="enterSportDetail(card.sportType)"
            @keydown.space.prevent="enterSportDetail(card.sportType)"
          >
            <div class="entry-card-top">
              <span class="entry-name">{{ card.label }}</span>
              <el-tag
                size="small"
                :type="card.summary.configured ? 'success' : 'info'"
                :effect="card.summary.configured ? 'light' : 'plain'"
              >
                {{ card.summary.configured ? '已配置' : '未配置' }}
              </el-tag>
            </div>

            <div class="entry-card-body">
              <div
                class="entry-price-range mono-text"
                :class="{ 'is-empty': !card.summary.configured }"
              >
                {{
                  card.summary.configured
                    ? formatPriceRange(card.summary.minAmount, card.summary.maxAmount)
                    : '尚未配置项目默认价格'
                }}
              </div>

              <div class="entry-metrics">
                <template v-if="card.summary.configured">
                  <span>
                    常规星期：覆盖 {{ card.summary.weeklyCoveredDays }}/7 天（{{
                      card.summary.weeklyCount
                    }}
                    条）
                  </span>
                  <span>特殊日期：{{ card.summary.specialDateCount }} 条</span>
                </template>
                <span v-else>点击进入配置常规星期与特殊日期分时价格</span>
              </div>
            </div>

            <div class="entry-card-footer">
              <span class="court-count-hint">
                关联场地 {{ card.courtCount }} 块（启用 {{ card.activeCourtCount }} 块）
              </span>
              <span class="entry-link">
                <span>{{ readonly ? '查看价格' : card.summary.configured ? '管理价格' : '去配置' }}</span>
                <el-icon><ArrowRight /></el-icon>
              </span>
            </div>
          </article>
        </div>
      </section>

      <section v-loading="loading" class="svp-surface-card pricing-overview-card">
        <div class="section-header">
          <div>
            <div class="title-row">
              <h2 class="section-title">场地专属价格</h2>
              <el-tag
                size="small"
                :type="configuredCourtCount > 0 ? 'warning' : 'info'"
                effect="light"
              >
                已配专属价 {{ configuredCourtCount }} / {{ courtCards.length }} 块
              </el-tag>
            </div>
            <p class="section-subtitle">
              独立为特定场地设置差异化分时单价；未配置专属价的时段将自动沿用所属运动项目默认价
            </p>
          </div>

          <div v-if="courtCards.length > 0" class="section-actions">
            <el-select v-model="courtConfigFilter" style="width: 148px">
              <el-option label="全部配置状态" value="ALL" />
              <el-option label="已配专属价" value="CONFIGURED" />
              <el-option label="沿用项目默认" value="UNCONFIGURED" />
            </el-select>
          </div>
        </div>

        <div v-if="courtCards.length > 0 && sportCards.length > 1" class="sport-filter-tabs">
          <button
            type="button"
            class="filter-pill"
            :class="{ 'is-active': courtSportFilter === 'ALL' }"
            @click="courtSportFilter = 'ALL'"
          >
            <span>全部项目</span>
            <span class="pill-count">{{ courtCards.length }}</span>
          </button>
          <button
            v-for="sportCard in sportCards"
            :key="sportCard.sportType"
            type="button"
            class="filter-pill"
            :class="{ 'is-active': courtSportFilter === sportCard.sportType }"
            @click="courtSportFilter = sportCard.sportType"
          >
            <span>{{ sportCard.label }}</span>
            <span class="pill-count">{{ sportCard.courtCount }}</span>
          </button>
        </div>

        <el-empty
          v-if="courtCards.length === 0"
          :image-size="68"
          description="当前场馆暂未添加具体场地，请先在「场地管理」中添加场地后再配置专属价格"
        />

        <el-empty
          v-else-if="filteredCourtCards.length === 0"
          :image-size="68"
          description="当前筛选条件下暂无匹配场地"
        />

        <div v-else class="court-cards-grid">
          <article
            v-for="card in filteredCourtCards"
            :key="card.court.courtId"
            class="entry-card court-entry-card"
            :class="{
              'is-configured': card.summary.configured,
              'is-unconfigured': !card.summary.configured,
              'is-disabled': card.court.courtStatus === 'DISABLED',
            }"
            role="button"
            tabindex="0"
            @click="enterCourtDetail(card.court.courtId)"
            @keydown.enter.prevent="enterCourtDetail(card.court.courtId)"
            @keydown.space.prevent="enterCourtDetail(card.court.courtId)"
          >
            <div class="entry-card-top">
              <div class="court-tag-group">
                <el-tag size="small" effect="plain">{{ card.sportLabel }}</el-tag>
                <el-tag
                  v-if="card.court.courtStatus === 'DISABLED'"
                  size="small"
                  type="info"
                  effect="light"
                >
                  已停用
                </el-tag>
              </div>
              <el-tag
                size="small"
                :type="card.summary.configured ? 'primary' : 'info'"
                :effect="card.summary.configured ? 'light' : 'plain'"
              >
                {{ card.summary.configured ? '已配专属价' : '沿用项目默认' }}
              </el-tag>
            </div>

            <div class="entry-card-body">
              <div class="court-entry-name">{{ card.displayName }}</div>

              <div
                v-if="card.summary.configured"
                class="entry-price-range mono-text"
              >
                {{ formatPriceRange(card.summary.minAmount, card.summary.maxAmount) }}
              </div>
              <div v-else class="court-fallback-hint">
                <template v-if="card.parentSportSummary.configured">
                  当前沿用「{{ card.sportLabel }}」默认价（<span class="mono-text">{{
                    formatPriceRange(
                      card.parentSportSummary.minAmount,
                      card.parentSportSummary.maxAmount,
                    )
                  }}</span
                  >）
                </template>
                <template v-else>
                  所属项目「{{ card.sportLabel }}」暂未设置默认价
                </template>
              </div>

              <div v-if="card.summary.configured" class="entry-metrics">
                <span>常规 {{ card.summary.weeklyCount }} 条</span>
                <span>特殊日期 {{ card.summary.specialDateCount }} 条</span>
              </div>
            </div>

            <div class="entry-card-footer">
              <span class="court-code-meta mono-text">编号 {{ card.court.courtCode }}</span>
              <span class="entry-link">
                <span>{{
                  readonly ? '查看专属价' : card.summary.configured ? '管理专属价' : '设置专属价'
                }}</span>
                <el-icon><ArrowRight /></el-icon>
              </span>
            </div>
          </article>
        </div>
      </section>
    </template>

    <!-- 二级详情：运动项目默认价（常规星期 + 特殊日期） -->
    <template v-else-if="viewMode === 'sport' && activeSportCard">
      <section class="svp-surface-card detail-context-card">
        <div class="context-top-bar">
          <el-button link :icon="ArrowLeft" class="back-overview-btn" @click="backToOverview">
            返回价格总览
          </el-button>
        </div>

        <div class="context-main-row">
          <div class="context-info">
            <div class="title-row">
              <h2 class="context-title">{{ activeSportCard.label }} · 项目默认价格</h2>
              <el-tag
                size="small"
                :type="activeSportCard.summary.configured ? 'success' : 'info'"
                :effect="activeSportCard.summary.configured ? 'light' : 'plain'"
              >
                {{ activeSportCard.summary.configured ? '已配置' : '未配置' }}
              </el-tag>
            </div>

            <div class="context-meta-strip">
              <span>
                价格区间：<strong class="mono-text">{{
                  formatPriceRange(
                    activeSportCard.summary.minAmount,
                    activeSportCard.summary.maxAmount,
                  )
                }}</strong>
              </span>
              <span>
                常规星期：覆盖 {{ activeSportCard.summary.weeklyCoveredDays }}/7 天（{{
                  activeSportCard.summary.weeklyCount
                }}
                条）
              </span>
              <span>特殊日期：{{ activeSportCard.summary.specialDateCount }} 条</span>
              <span>关联场地：{{ activeSportCard.courtCount }} 块</span>
            </div>
          </div>

          <div class="section-actions">
            <el-button :loading="loading" :icon="Refresh" @click="fetchRules">刷新</el-button>
            <el-button
              v-if="!readonly"
              type="primary"
              :icon="Plus"
              :disabled="!canWrite"
              @click="openCreateDialog({ calendarScope: 'WEEKLY' })"
            >
              新增价格规则
            </el-button>
          </div>
        </div>
      </section>

      <PriceRuleDetailSections
        :scope-label="activeSportCard.label"
        price-scope="SPORT_TYPE"
        :weekly-rules="activeWeeklyRules"
        :special-date-rules="activeSpecialDateRules"
        :loading="loading"
        :readonly="readonly"
        :can-write="canWrite"
        :deleting-id="deletingId"
        @create="openCreateDialog"
        @edit="openEditDialog"
        @delete="handleDelete"
      />
    </template>

    <!-- 二级详情：具体场地专属价格（常规星期 + 特殊日期） -->
    <template v-else-if="viewMode === 'court' && activeCourtCard">
      <section class="svp-surface-card detail-context-card">
        <div class="context-top-bar">
          <el-button link :icon="ArrowLeft" class="back-overview-btn" @click="backToOverview">
            返回价格总览
          </el-button>
        </div>

        <div class="context-main-row">
          <div class="context-info">
            <div class="title-row">
              <h2 class="context-title">{{ activeCourtCard.displayName }} · 场地专属价格</h2>
              <el-tag size="small" effect="plain">
                所属项目：{{ activeCourtCard.sportLabel }}
              </el-tag>
              <el-tag
                v-if="activeCourtCard.court.courtStatus === 'DISABLED'"
                size="small"
                type="info"
                effect="light"
              >
                场地已停用
              </el-tag>
              <el-tag
                size="small"
                :type="activeCourtCard.summary.configured ? 'primary' : 'info'"
                :effect="activeCourtCard.summary.configured ? 'light' : 'plain'"
              >
                {{ activeCourtCard.summary.configured ? '已配专属价' : '沿用项目默认' }}
              </el-tag>
            </div>

            <div class="context-meta-strip">
              <span>
                专属价区间：<strong class="mono-text">{{
                  formatPriceRange(
                    activeCourtCard.summary.minAmount,
                    activeCourtCard.summary.maxAmount,
                  )
                }}</strong>
              </span>
              <span>常规专属规则：{{ activeCourtCard.summary.weeklyCount }} 条</span>
              <span>特殊日期专属规则：{{ activeCourtCard.summary.specialDateCount }} 条</span>
            </div>
          </div>

          <div class="section-actions">
            <el-button :loading="loading" :icon="Refresh" @click="fetchRules">刷新</el-button>
            <el-button
              v-if="!readonly"
              type="primary"
              :icon="Plus"
              :disabled="!canWrite"
              @click="openCreateDialog({ calendarScope: 'WEEKLY' })"
            >
              新增专属价格
            </el-button>
          </div>
        </div>

        <div class="court-inheritance-banner">
          <span>
            优先级说明：特殊日期专属价 &gt; 常规星期专属价 &gt; 所属项目「{{
              activeCourtCard.sportLabel
            }}」默认价（当前：<span class="mono-text">{{
              formatPriceRange(
                activeCourtCard.parentSportSummary.minAmount,
                activeCourtCard.parentSportSummary.maxAmount,
              )
            }}</span
            >）
          </span>
          <el-button
            link
            type="primary"
            @click="enterSportDetail(activeCourtCard.court.sportType)"
          >
            查看「{{ activeCourtCard.sportLabel }}」默认价
            <el-icon class="el-icon--right"><ArrowRight /></el-icon>
          </el-button>
        </div>
      </section>

      <PriceRuleDetailSections
        :scope-label="activeCourtCard.displayName"
        price-scope="COURT"
        :weekly-rules="activeWeeklyRules"
        :special-date-rules="activeSpecialDateRules"
        :loading="loading"
        :readonly="readonly"
        :can-write="canWrite"
        :deleting-id="deletingId"
        @create="openCreateDialog"
        @edit="openEditDialog"
        @delete="handleDelete"
      />
    </template>

    <PriceRuleEditorDialog
      v-model="editorVisible"
      :venue-id="venue.venueId"
      :target="editorTarget"
      :editing-rule="editingRule"
      :initial-calendar-scope="initialCalendarScope"
      :initial-weekday="initialWeekday"
      :existing-rules="allRules"
      :can-write="canWrite"
      @saved="fetchRules"
    />
  </div>
</template>

<style scoped>
.pricing-panel-wrap {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.pricing-overview-card,
.detail-context-card {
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

.title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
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

.sport-filter-tabs {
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

.sport-cards-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(264px, 1fr));
  gap: 16px;
}

.court-cards-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(252px, 1fr));
  gap: 16px;
}

.entry-card {
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-lg);
  background: var(--svp-bg-card);
  padding: 16px 20px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 16px;
  cursor: pointer;
  transition:
    border-color var(--svp-duration-fast) var(--svp-ease),
    box-shadow var(--svp-duration-fast) var(--svp-ease),
    background-color var(--svp-duration-fast) var(--svp-ease);
}

.entry-card.is-unconfigured {
  background: var(--svp-bg-subtle);
  border-style: dashed;
  border-color: var(--svp-border-strong);
}

.entry-card.is-disabled {
  opacity: 0.85;
}

.entry-card:hover,
.entry-card:focus-visible {
  outline: none;
  border-color: var(--svp-primary);
  border-style: solid;
  background: var(--svp-bg-card);
  box-shadow: var(--svp-shadow-sm);
}

.entry-card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.court-tag-group {
  display: flex;
  align-items: center;
  gap: 8px;
}

.entry-name {
  font-size: 16px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.court-entry-name {
  font-size: 15px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.entry-card-body {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.entry-price-range {
  font-size: 16px;
  font-weight: 600;
  color: var(--svp-primary);
  line-height: 1.3;
}

.entry-price-range.is-empty {
  font-size: 14px;
  font-weight: 500;
  color: var(--svp-text-muted);
}

.court-fallback-hint {
  font-size: 12px;
  line-height: 1.5;
  color: var(--svp-text-muted);
}

.entry-metrics {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  color: var(--svp-text-secondary);
}

.entry-card-footer {
  padding-top: 12px;
  border-top: 1px solid var(--svp-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 12px;
}

.court-count-hint,
.court-code-meta {
  color: var(--svp-text-muted);
}

.entry-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-weight: 500;
  color: var(--svp-primary);
}

.context-top-bar {
  display: flex;
  align-items: center;
}

.back-overview-btn {
  padding: 0;
  font-size: 13px;
}

.context-main-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.context-info {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.context-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.context-meta-strip {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 16px;
  font-size: 13px;
  color: var(--svp-text-secondary);
}

.court-inheritance-banner {
  padding: 12px 16px;
  border-radius: var(--svp-radius-md);
  background: var(--svp-primary-soft);
  border: 1px solid var(--svp-primary-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  font-size: 12px;
  color: var(--svp-text-secondary);
}
</style>

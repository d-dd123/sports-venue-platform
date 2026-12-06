<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { ArrowLeft, Location, Phone, Refresh, Shop } from '@element-plus/icons-vue';
import { courtApi } from '@/api/court';
import { venueApi } from '@/api/venue';
import VenuePricingPanel from '@/components/pricing/VenuePricingPanel.vue';
import VenueSchedulePanel from '@/components/schedule/VenueSchedulePanel.vue';
import { isApiRequestError } from '@/types/api';
import {
  formatCourtDisplayName,
  type CourtStatus,
  type CourtSummary,
} from '@/types/court';
import {
  SPORT_TYPE_LABEL_MAP,
  type SportType,
  type VenueReviewStatus,
  type VenueStatus,
  type VenueSummary,
} from '@/types/venue';

type AdminVenueActionMode = 'APPROVE' | 'REJECT' | 'FORCE_OFFLINE' | 'RESTORE';

const route = useRoute();
const router = useRouter();

const venueId = computed(() => String(route.params.venueId || ''));
const backMerchantId = computed(() => {
  const raw = route.query.merchantId;
  return typeof raw === 'string' && raw.trim() ? raw.trim() : '';
});

const loadingVenue = ref(false);
const loadingCourts = ref(false);
const venue = ref<VenueSummary | null>(null);
const courts = ref<CourtSummary[]>([]);

const activeSportTab = ref<string>('ALL');
const statusFilter = ref<CourtStatus | 'ALL'>('ALL');
const activeWorkspaceTab = ref<'courts' | 'schedules' | 'pricing'>('courts');

const actionDialogVisible = ref(false);
const actionSubmitting = ref(false);
const actionMode = ref<AdminVenueActionMode>('APPROVE');
const actionFormRef = ref<FormInstance>();
const actionForm = reactive({
  reason: '',
});

const actionRules: FormRules<typeof actionForm> = {
  reason: [
    { required: true, message: '请输入审核或监管说明', trigger: ['blur', 'change'] },
    { max: 512, message: '说明长度不能超过 512 个字符', trigger: ['blur', 'change'] },
  ],
};

const reviewStatusMeta: Record<
  VenueReviewStatus,
  { label: string; type: 'warning' | 'success' | 'danger' }
> = {
  PENDING: { label: '待审核', type: 'warning' },
  APPROVED: { label: '已通过', type: 'success' },
  REJECTED: { label: '已驳回', type: 'danger' },
};

const venueStatusMeta: Record<
  VenueStatus,
  { label: string; type: 'info' | 'success' | 'warning' | 'danger' }
> = {
  OFFLINE: { label: '未上架', type: 'info' },
  OPEN: { label: '营业中', type: 'success' },
  PAUSED: { label: '暂停营业', type: 'warning' },
  FORCED_OFFLINE: { label: '平台强制下架', type: 'danger' },
};

const courtStatusMeta: Record<CourtStatus, { label: string; type: 'success' | 'info' }> = {
  ACTIVE: { label: '启用中', type: 'success' },
  DISABLED: { label: '已停用', type: 'info' },
};

const actionTitleMap: Record<AdminVenueActionMode, string> = {
  APPROVE: '通过场馆审核',
  REJECT: '驳回场馆审核',
  FORCE_OFFLINE: '平台强制下架场馆',
  RESTORE: '恢复强下架场馆',
};

const activeCourtCount = computed(
  () => courts.value.filter((item) => item.courtStatus === 'ACTIVE').length,
);

const disabledCourtCount = computed(
  () => courts.value.filter((item) => item.courtStatus === 'DISABLED').length,
);

const sportTabItems = computed(() =>
  (venue.value?.sportTypes ?? []).map((sport) => ({
    value: sport,
    label: SPORT_TYPE_LABEL_MAP[sport] ?? sport,
    count: courts.value.filter((c) => c.sportType === sport).length,
  })),
);

const filteredCourts = computed(() =>
  courts.value.filter((item) => {
    if (activeSportTab.value !== 'ALL' && item.sportType !== activeSportTab.value) {
      return false;
    }
    if (statusFilter.value !== 'ALL' && item.courtStatus !== statusFilter.value) {
      return false;
    }
    return true;
  }),
);

function formatSportLabel(sport: SportType): string {
  return SPORT_TYPE_LABEL_MAP[sport] ?? sport;
}

function formatLocation(v: VenueSummary): string {
  return [v.province, v.city, v.district].filter(Boolean).join(' / ');
}

function formatDateTime(value?: string | null): string {
  if (!value) {
    return '-';
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

function goBack(): void {
  const targetMerchantId = backMerchantId.value || venue.value?.merchantId;
  void router.push({
    name: 'admin',
    query: targetMerchantId ? { merchantId: targetMerchantId } : {},
  });
}

async function fetchVenue(): Promise<void> {
  if (!venueId.value) {
    return;
  }
  loadingVenue.value = true;
  try {
    let currentPage = 1;
    let found: VenueSummary | null = null;
    while (!found) {
      const result = await venueApi.listAdminVenues({ page: currentPage, pageSize: 100 });
      found = result.items.find((item) => item.venueId === venueId.value) ?? null;
      if (found || currentPage * result.pageSize >= result.total || result.items.length === 0) {
        break;
      }
      currentPage += 1;
    }
    if (!found) {
      ElMessage.error('未找到该场馆');
      goBack();
      return;
    }
    venue.value = found;
    if (
      activeSportTab.value !== 'ALL' &&
      !found.sportTypes.includes(activeSportTab.value as SportType)
    ) {
      activeSportTab.value = 'ALL';
    }
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载场馆信息失败');
  } finally {
    loadingVenue.value = false;
  }
}

async function fetchCourts(): Promise<void> {
  if (!venueId.value) {
    return;
  }
  loadingCourts.value = true;
  try {
    courts.value = await courtApi.listVenueCourts(venueId.value);
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载场地列表失败');
  } finally {
    loadingCourts.value = false;
  }
}

async function refreshAll(): Promise<void> {
  await Promise.all([fetchVenue(), fetchCourts()]);
}

function openActionDialog(mode: AdminVenueActionMode): void {
  actionMode.value = mode;
  actionForm.reason =
    mode === 'APPROVE'
      ? '场馆信息核验通过，允许商家配置营业状态'
      : mode === 'RESTORE'
        ? '整改核验通过，解除平台强制下架并恢复为未上架状态'
        : '';
  actionDialogVisible.value = true;
}

async function submitAction(): Promise<void> {
  if (actionSubmitting.value || !actionFormRef.value || !venue.value) {
    return;
  }
  const valid = await actionFormRef.value.validate().catch(() => false);
  if (!valid) {
    return;
  }

  actionSubmitting.value = true;
  try {
    const reason = actionForm.reason.trim();
    if (actionMode.value === 'APPROVE' || actionMode.value === 'REJECT') {
      venue.value = await venueApi.reviewVenue(venue.value.venueId, {
        decision: actionMode.value,
        reason,
      });
    } else if (actionMode.value === 'FORCE_OFFLINE') {
      venue.value = await venueApi.forceOfflineVenue(venue.value.venueId, { reason });
    } else {
      venue.value = await venueApi.restoreVenue(venue.value.venueId, { reason });
    }

    ElMessage.success('操作成功');
    actionDialogVisible.value = false;
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '操作失败，请稍后重试');
  } finally {
    actionSubmitting.value = false;
  }
}

watch(
  () => venueId.value,
  () => {
    void refreshAll();
  },
);

onMounted(() => {
  void refreshAll();
});
</script>

<template>
  <div class="admin-venue-detail-page">
    <div class="top-nav-bar">
      <el-button link :icon="ArrowLeft" class="back-btn" @click="goBack">
        返回商家与场馆管理
      </el-button>
    </div>

    <section v-loading="loadingVenue" class="svp-surface-card venue-hero-card">
      <template v-if="venue">
        <div class="hero-main">
          <div class="hero-title-row">
            <h1 class="venue-title">{{ venue.venueName }}</h1>
            <div class="hero-badges">
              <el-tag
                size="small"
                :type="reviewStatusMeta[venue.reviewStatus]?.type ?? 'info'"
                effect="light"
              >
                审核：{{ reviewStatusMeta[venue.reviewStatus]?.label ?? venue.reviewStatus }}
              </el-tag>
              <el-tag
                size="small"
                :type="venueStatusMeta[venue.venueStatus]?.type ?? 'info'"
                effect="light"
              >
                状态：{{ venueStatusMeta[venue.venueStatus]?.label ?? venue.venueStatus }}
              </el-tag>
            </div>
          </div>

          <div class="hero-meta-grid">
            <div class="meta-item">
              <el-icon><Shop /></el-icon>
              <span>
                所属商家：{{ venue.merchantName || '-' }}（<span class="mono-text">{{
                  venue.merchantId
                }}</span
                >）
              </span>
            </div>
            <div class="meta-item">
              <el-icon><Location /></el-icon>
              <span>{{ formatLocation(venue) }} · {{ venue.address }}</span>
            </div>
            <div class="meta-item">
              <el-icon><Phone /></el-icon>
              <span class="mono-text">{{ venue.contactPhone }}</span>
            </div>
            <div class="meta-item mono-text">场馆 ID: {{ venue.venueId }}</div>
          </div>

          <p v-if="venue.description" class="venue-desc">{{ venue.description }}</p>

          <div class="hero-sports">
            <span class="sports-prefix">已开通项目：</span>
            <el-tag
              v-for="sport in venue.sportTypes"
              :key="sport"
              size="small"
              effect="plain"
            >
              {{ formatSportLabel(sport) }}
            </el-tag>
          </div>
        </div>

        <div class="hero-actions">
          <template v-if="venue.reviewStatus === 'PENDING'">
            <el-button type="primary" @click="openActionDialog('APPROVE')">通过审核</el-button>
            <el-button type="danger" plain @click="openActionDialog('REJECT')">驳回审核</el-button>
          </template>

          <el-button
            v-if="venue.venueStatus !== 'FORCED_OFFLINE'"
            type="danger"
            plain
            @click="openActionDialog('FORCE_OFFLINE')"
          >
            强制下架
          </el-button>
          <el-button v-else type="success" @click="openActionDialog('RESTORE')">
            恢复上架
          </el-button>
        </div>
      </template>
    </section>

    <el-alert
      v-if="venue && venue.statusReason && (venue.venueStatus === 'FORCED_OFFLINE' || venue.reviewStatus === 'REJECTED')"
      :type="venue.venueStatus === 'FORCED_OFFLINE' ? 'error' : 'warning'"
      :closable="false"
      show-icon
      :title="
        venue.venueStatus === 'FORCED_OFFLINE'
          ? `当前强制下架原因：${venue.statusReason}`
          : `最近审核驳回原因：${venue.statusReason}`
      "
    />

    <section class="stats-grid">
      <div class="svp-surface-card stat-card">
        <div class="stat-label">场地总数</div>
        <div class="stat-value mono-text">{{ courts.length }}</div>
      </div>
      <div class="svp-surface-card stat-card">
        <div class="stat-label">启用中</div>
        <div class="stat-value mono-text is-success">{{ activeCourtCount }}</div>
      </div>
      <div class="svp-surface-card stat-card">
        <div class="stat-label">已停用</div>
        <div class="stat-value mono-text is-muted">{{ disabledCourtCount }}</div>
      </div>
      <div class="svp-surface-card stat-card">
        <div class="stat-label">支持运动项目</div>
        <div class="stat-value mono-text is-primary">{{ venue?.sportTypes.length ?? 0 }}</div>
      </div>
    </section>

    <el-tabs v-model="activeWorkspaceTab" class="workspace-tabs">
      <el-tab-pane label="场地核查" name="courts">
        <section class="svp-surface-card courts-panel">
      <div class="panel-header">
        <div>
          <h2 class="panel-title">场馆场地总览（只读核查）</h2>
          <p class="panel-subtitle">平台管理员可在此核查该场馆下所有场地配置及启用状态</p>
        </div>

        <div class="panel-controls">
          <el-select v-model="statusFilter" style="width: 128px">
            <el-option label="全部状态" value="ALL" />
            <el-option label="启用中" value="ACTIVE" />
            <el-option label="已停用" value="DISABLED" />
          </el-select>

          <el-button :loading="loadingCourts" :icon="Refresh" @click="refreshAll">刷新</el-button>
        </div>
      </div>

      <div class="sport-filter-tabs">
        <button
          type="button"
          class="filter-pill"
          :class="{ 'is-active': activeSportTab === 'ALL' }"
          @click="activeSportTab = 'ALL'"
        >
          <span>全部项目</span>
          <span class="pill-count">{{ courts.length }}</span>
        </button>
        <button
          v-for="item in sportTabItems"
          :key="item.value"
          type="button"
          class="filter-pill"
          :class="{ 'is-active': activeSportTab === item.value }"
          @click="activeSportTab = item.value"
        >
          <span>{{ item.label }}</span>
          <span class="pill-count">{{ item.count }}</span>
        </button>
      </div>

      <div v-loading="loadingCourts" class="courts-grid-wrap">
        <el-empty
          v-if="!loadingCourts && filteredCourts.length === 0"
          :description="
            courts.length === 0 ? '该场馆暂未配置任何场地' : '当前筛选条件下暂无场地'
          "
        />

        <div v-else class="courts-grid">
          <article
            v-for="court in filteredCourts"
            :key="court.courtId"
            class="court-card"
            :class="{ 'is-disabled': court.courtStatus === 'DISABLED' }"
          >
            <div class="court-card-top">
              <el-tag size="small" effect="plain">
                {{ formatSportLabel(court.sportType) }}
              </el-tag>
              <el-tag
                size="small"
                :type="courtStatusMeta[court.courtStatus]?.type ?? 'info'"
                effect="light"
              >
                {{ courtStatusMeta[court.courtStatus]?.label ?? court.courtStatus }}
              </el-tag>
            </div>

            <div class="court-card-body">
              <div class="court-code-badge mono-text">{{ court.courtCode }}</div>
              <div class="court-title">
                {{ formatCourtDisplayName(court.sportType, court.courtCode) }}
              </div>
              <div class="court-updated">更新于 {{ formatDateTime(court.updatedAt) }}</div>
            </div>
          </article>
        </div>
      </div>
    </section>
      </el-tab-pane>

      <el-tab-pane label="营业排期" name="schedules" lazy>
        <VenueSchedulePanel v-if="venue" :venue="venue" readonly />
      </el-tab-pane>

      <el-tab-pane label="价格规则" name="pricing" lazy>
        <VenuePricingPanel v-if="venue" :venue="venue" :courts="courts" readonly />
      </el-tab-pane>
    </el-tabs>

    <el-dialog
      v-model="actionDialogVisible"
      :title="actionTitleMap[actionMode]"
      width="460px"
      :close-on-click-modal="false"
      :close-on-press-escape="!actionSubmitting"
      :show-close="!actionSubmitting"
      destroy-on-close
    >
      <div v-if="venue" class="target-summary">
        <div><strong>场馆名称：</strong>{{ venue.venueName }}</div>
        <div>
          <strong>所属商家：</strong>{{ venue.merchantName || '-' }}（<span class="mono-text">{{
            venue.merchantId
          }}</span
          >）
        </div>
        <div><strong>所在区域：</strong>{{ formatLocation(venue) }} · {{ venue.address }}</div>
      </div>

      <el-form
        ref="actionFormRef"
        :model="actionForm"
        :rules="actionRules"
        label-position="top"
        require-asterisk-position="right"
      >
        <el-form-item label="审核/监管说明（必填）" prop="reason">
          <el-input
            v-model="actionForm.reason"
            type="textarea"
            :rows="3"
            maxlength="512"
            show-word-limit
            placeholder="请输入审核意见、强制下架依据或恢复说明"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="actionSubmitting" @click="actionDialogVisible = false">
            取消
          </el-button>
          <el-button
            :type="actionMode === 'REJECT' || actionMode === 'FORCE_OFFLINE' ? 'danger' : 'primary'"
            :loading="actionSubmitting"
            @click="submitAction"
          >
            确认提交
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.admin-venue-detail-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.top-nav-bar {
  display: flex;
  align-items: center;
}

.back-btn {
  font-size: 13px;
  padding: 0;
}

.venue-hero-card {
  padding: 20px 24px;
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 20px;
  flex-wrap: wrap;
}

.hero-main {
  flex: 1;
  min-width: 280px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.hero-title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}

.venue-title {
  margin: 0;
  font-size: 20px;
  font-weight: 700;
  color: var(--svp-text-primary);
}

.hero-badges {
  display: flex;
  align-items: center;
  gap: 8px;
}

.hero-meta-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  font-size: 13px;
  color: var(--svp-text-secondary);
}

.meta-item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.venue-desc {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--svp-text-muted);
}

.hero-sports {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.sports-prefix {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.hero-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.stat-card {
  padding: 16px 20px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.stat-label {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.stat-value {
  font-size: 24px;
  font-weight: 700;
  color: var(--svp-text-primary);
  line-height: 1.2;
}

.stat-value.is-success {
  color: var(--svp-success);
}

.stat-value.is-muted {
  color: var(--svp-text-muted);
}

.stat-value.is-primary {
  color: var(--svp-primary);
}

.courts-panel {
  padding: 20px 24px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.panel-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.panel-subtitle {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--svp-text-muted);
}

.panel-controls {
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
  font-size: 13px;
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

.courts-grid-wrap {
  min-height: 160px;
}

.courts-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(224px, 1fr));
  gap: 16px;
}

.court-card {
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-card);
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.court-card.is-disabled {
  background: var(--svp-bg-subtle);
  opacity: 0.82;
}

.court-card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.court-card-body {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.court-code-badge {
  font-size: 24px;
  font-weight: 700;
  color: var(--svp-text-primary);
  line-height: 1.1;
}

.court-title {
  font-size: 14px;
  font-weight: 500;
  color: var(--svp-text-secondary);
}

.court-updated {
  margin-top: 4px;
  font-size: 12px;
  color: var(--svp-text-muted);
}

.target-summary {
  padding: 12px 16px;
  margin-bottom: 16px;
  border-radius: var(--svp-radius-md);
  background-color: var(--svp-bg-subtle);
  border: 1px solid var(--svp-border);
  font-size: 13px;
  line-height: 1.7;
  color: var(--svp-text-secondary);
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

@media (max-width: 900px) {
  .stats-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>

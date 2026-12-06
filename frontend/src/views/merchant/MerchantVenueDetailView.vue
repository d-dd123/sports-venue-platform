<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus';
import { ArrowDown, ArrowLeft, Edit, Location, Phone, Plus, Refresh, WarningFilled } from '@element-plus/icons-vue';
import { appealApi } from '@/api/appeal';
import { courtApi } from '@/api/court';
import { venueApi } from '@/api/venue';
import GovernanceAppealDialog from '@/components/merchant/GovernanceAppealDialog.vue';
import VenueFormDialog from '@/components/merchant/VenueFormDialog.vue';
import VenuePricingPanel from '@/components/pricing/VenuePricingPanel.vue';
import VenueSchedulePanel from '@/components/schedule/VenueSchedulePanel.vue';
import { useMerchantStore } from '@/stores/merchant';
import { isApiRequestError } from '@/types/api';
import type { GovernanceAppealSummary } from '@/types/appeal';
import {
  formatCourtDisplayName,
  predictNextCourtCode,
  type CourtStatus,
  type CourtSummary,
} from '@/types/court';
import {
  SPORT_TYPE_LABEL_MAP,
  type MerchantVenueTargetStatus,
  type SportType,
  type VenueReviewStatus,
  type VenueStatus,
  type VenueSummary,
} from '@/types/venue';

const route = useRoute();
const router = useRouter();
const merchantStore = useMerchantStore();

const venueId = computed(() => String(route.params.venueId || ''));

const loadingVenue = ref(false);
const loadingCourts = ref(false);
const creatingCourt = ref(false);
const statusUpdatingVenue = ref(false);
const statusUpdatingCourtId = ref<string | null>(null);

const venue = ref<VenueSummary | null>(null);
const courts = ref<CourtSummary[]>([]);
const pendingVenueAppeal = ref<GovernanceAppealSummary | null>(null);
const appealDialogVisible = ref(false);

const activeSportTab = ref<string>('ALL');
const statusFilter = ref<CourtStatus | 'ALL'>('ALL');
const activeWorkspaceTab = ref<'courts' | 'schedules' | 'pricing'>('courts');

const venueEditDialogVisible = ref(false);

const courtEditDialogVisible = ref(false);
const courtEditSubmitting = ref(false);
const courtEditError = ref('');
const editingCourt = ref<CourtSummary | null>(null);
const courtEditFormRef = ref<FormInstance>();
const courtEditForm = reactive<{
  sportType: SportType | '';
  courtCode: string;
}>({
  sportType: '',
  courtCode: '',
});

const courtEditRules: FormRules<typeof courtEditForm> = {
  sportType: [{ required: true, message: '请选择运动类型', trigger: 'change' }],
  courtCode: [{ max: 48, message: '场地编号长度不能超过 48 个字符', trigger: 'blur' }],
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

const targetStatusLabelMap: Record<MerchantVenueTargetStatus, string> = {
  OPEN: '开启营业',
  PAUSED: '暂停营业',
  OFFLINE: '下架场馆',
};

const isMerchantDisabled = computed(() => merchantStore.isDisabled);
const isForcedOffline = computed(() => venue.value?.venueStatus === 'FORCED_OFFLINE');
const canWriteVenue = computed(() => Boolean(venue.value) && !isMerchantDisabled.value);
const canWriteCourts = computed(
  () => Boolean(venue.value) && !isForcedOffline.value && !isMerchantDisabled.value,
);

const activeCourtCount = computed(
  () => courts.value.filter((item) => item.courtStatus === 'ACTIVE').length,
);

const disabledCourtCount = computed(
  () => courts.value.filter((item) => item.courtStatus === 'DISABLED').length,
);

const sportTabItems = computed(() => {
  const supported = venue.value?.sportTypes ?? [];
  return supported.map((sport) => ({
    value: sport,
    label: SPORT_TYPE_LABEL_MAP[sport] ?? sport,
    count: courts.value.filter((c) => c.sportType === sport).length,
    nextCode: predictNextCourtCode(courts.value, sport),
  }));
});

const singleDirectSport = computed<SportType | null>(() => {
  const supported = venue.value?.sportTypes ?? [];
  if (supported.length === 1) {
    return supported[0] ?? null;
  }
  if (activeSportTab.value !== 'ALL' && supported.includes(activeSportTab.value as SportType)) {
    return activeSportTab.value as SportType;
  }
  return null;
});

const singleDirectNextCode = computed(() =>
  singleDirectSport.value ? predictNextCourtCode(courts.value, singleDirectSport.value) : '01',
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
  void router.push('/merchant');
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
      const result = await venueApi.listMyVenues({ page: currentPage, pageSize: 100 });
      found = result.items.find((item) => item.venueId === venueId.value) ?? null;
      if (found || currentPage * result.pageSize >= result.total || result.items.length === 0) {
        break;
      }
      currentPage += 1;
    }
    if (!found) {
      ElMessage.error('未找到该场馆或无权访问');
      await router.replace('/merchant');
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

async function fetchPendingVenueAppeal(): Promise<void> {
  if (!venue.value || venue.value.venueStatus !== 'FORCED_OFFLINE') {
    pendingVenueAppeal.value = null;
    return;
  }
  try {
    const page = await appealApi.listMyAppeals({
      targetType: 'VENUE',
      status: 'PENDING',
      page: 1,
      pageSize: 50,
    });
    pendingVenueAppeal.value =
      page.items.find((item) => item.venueId === venue.value?.venueId) ?? null;
  } catch {
    pendingVenueAppeal.value = null;
  }
}

async function refreshAll(): Promise<void> {
  await Promise.all([merchantStore.fetchMyMerchant(), fetchVenue(), fetchCourts()]);
  await fetchPendingVenueAppeal();
}

async function handleCreateCourt(sportType: SportType): Promise<void> {
  if (!canWriteCourts.value || creatingCourt.value || !venue.value) {
    return;
  }
  creatingCourt.value = true;
  try {
    const created = await courtApi.createCourt(venue.value.venueId, { sportType });
    ElMessage.success(
      `已新增 ${formatCourtDisplayName(created.sportType, created.courtCode)}`,
    );
    await fetchCourts();
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '新增场地失败');
  } finally {
    creatingCourt.value = false;
  }
}

function handleDropdownCreate(command: string): void {
  void handleCreateCourt(command as SportType);
}

function openEditCourtDialog(court: CourtSummary): void {
  if (!canWriteCourts.value) {
    return;
  }
  editingCourt.value = court;
  courtEditError.value = '';
  courtEditForm.sportType = court.sportType;
  courtEditForm.courtCode = court.courtCode;
  courtEditDialogVisible.value = true;
  courtEditFormRef.value?.clearValidate();
}

watch(
  () => courtEditForm.sportType,
  (newSport, oldSport) => {
    if (!editingCourt.value || !oldSport || newSport === oldSport) {
      return;
    }
    // 切换运动类型时清空编号，留空由服务端自动按目标项目顺延递增分配
    if (courtEditForm.courtCode === editingCourt.value.courtCode) {
      courtEditForm.courtCode = '';
    }
  },
);

async function submitCourtEdit(): Promise<void> {
  if (
    courtEditSubmitting.value ||
    !courtEditFormRef.value ||
    !venue.value ||
    !editingCourt.value ||
    !courtEditForm.sportType
  ) {
    return;
  }
  courtEditError.value = '';
  const valid = await courtEditFormRef.value.validate().catch(() => false);
  if (!valid) {
    return;
  }

  courtEditSubmitting.value = true;
  try {
    const trimmedCode = courtEditForm.courtCode.trim();
    const updated = await courtApi.updateCourt(venue.value.venueId, editingCourt.value.courtId, {
      sportType: courtEditForm.sportType as SportType,
      courtCode: trimmedCode || undefined,
    });
    ElMessage.success(
      `已更新为 ${formatCourtDisplayName(updated.sportType, updated.courtCode)}`,
    );
    courtEditDialogVisible.value = false;
    await fetchCourts();
  } catch (error) {
    courtEditError.value = isApiRequestError(error) ? error.message : '修改场地失败';
  } finally {
    courtEditSubmitting.value = false;
  }
}

async function toggleCourtStatus(court: CourtSummary): Promise<void> {
  if (!canWriteCourts.value || !venue.value) {
    return;
  }
  const targetStatus: CourtStatus = court.courtStatus === 'ACTIVE' ? 'DISABLED' : 'ACTIVE';
  const actionText = targetStatus === 'DISABLED' ? '停用' : '启用';
  const displayName = formatCourtDisplayName(court.sportType, court.courtCode);

  try {
    await ElMessageBox.confirm(`确认${actionText}「${displayName}」吗？`, '确认场地状态变更', {
      confirmButtonText: '确认',
      cancelButtonText: '取消',
      type: targetStatus === 'DISABLED' ? 'warning' : 'info',
    });
  } catch {
    return;
  }

  statusUpdatingCourtId.value = court.courtId;
  try {
    await courtApi.updateCourtStatus(venue.value.venueId, court.courtId, {
      courtStatus: targetStatus,
    });
    ElMessage.success(`${displayName} 已${actionText}`);
    await fetchCourts();
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : `${actionText}失败`);
  } finally {
    statusUpdatingCourtId.value = null;
  }
}

async function handleVenueStatusAction(targetStatus: MerchantVenueTargetStatus): Promise<void> {
  if (!venue.value || statusUpdatingVenue.value) {
    return;
  }
  const actionText = targetStatusLabelMap[targetStatus];
  try {
    await ElMessageBox.confirm(
      `确认将场馆「${venue.value.venueName}」切换为「${actionText}」吗？`,
      '确认状态变更',
      {
        confirmButtonText: '确认',
        cancelButtonText: '取消',
        type: targetStatus === 'OFFLINE' ? 'warning' : 'info',
      },
    );
  } catch {
    return;
  }

  statusUpdatingVenue.value = true;
  try {
    venue.value = await venueApi.updateVenueStatus(venue.value.venueId, {
      venueStatus: targetStatus,
    });
    ElMessage.success(`场馆已切换为${actionText}`);
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '更新场馆状态失败');
  } finally {
    statusUpdatingVenue.value = false;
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
  <div class="venue-workspace-page">
    <div class="top-nav-bar">
      <el-button link :icon="ArrowLeft" class="back-btn" @click="goBack">
        返回场馆列表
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
              <el-icon><Location /></el-icon>
              <span>{{ formatLocation(venue) }} · {{ venue.address }}</span>
            </div>
            <div class="meta-item">
              <el-icon><Phone /></el-icon>
              <span class="mono-text">{{ venue.contactPhone }}</span>
            </div>
            <div class="meta-item mono-text">ID: {{ venue.venueId }}</div>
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
          <el-button
            :icon="Edit"
            :disabled="!canWriteVenue"
            @click="venueEditDialogVisible = true"
          >
            编辑场馆信息
          </el-button>
          <template v-if="venue.reviewStatus === 'APPROVED' && !isForcedOffline && !isMerchantDisabled">
            <el-button
              v-if="venue.venueStatus !== 'OPEN'"
              type="success"
              :loading="statusUpdatingVenue"
              @click="handleVenueStatusAction('OPEN')"
            >
              开启营业
            </el-button>
            <el-button
              v-if="venue.venueStatus === 'OPEN'"
              type="warning"
              plain
              :loading="statusUpdatingVenue"
              @click="handleVenueStatusAction('PAUSED')"
            >
              暂停营业
            </el-button>
            <el-button
              v-if="venue.venueStatus !== 'OFFLINE'"
              type="info"
              plain
              :loading="statusUpdatingVenue"
              @click="handleVenueStatusAction('OFFLINE')"
            >
              下架场馆
            </el-button>
          </template>
        </div>
      </template>
    </section>

    <section v-if="isForcedOffline" class="forced-offline-card">
      <div class="forced-offline-main">
        <div class="forced-offline-icon">
          <el-icon><WarningFilled /></el-icon>
        </div>
        <div class="forced-offline-copy">
          <div class="forced-offline-title">该场馆已被平台强制下架</div>
          <p class="forced-offline-reason">
            下架原因：{{
              venue?.statusReason || '平台管理员已强制下架该场馆，请核查整改后提交申诉'
            }}
          </p>
          <p class="forced-offline-desc">
            当前仅支持查看场地、排期与价格配置，暂不可新增/启停场地或调整营业排期、价格规则。
            <template v-if="isMerchantDisabled">
              当前商家主体亦处于停用状态，需先提交并完成商家恢复申诉后，方可单独申诉该场馆。
            </template>
            <template v-else>
              完成整改后请提交整改申诉；申诉通过后场馆将恢复为「未上架」，由您自行重新上架。
            </template>
          </p>
        </div>
      </div>

      <div class="forced-offline-actions">
        <el-button
          v-if="isMerchantDisabled"
          plain
          @click="router.push('/merchant/appeals')"
        >
          先前往申诉恢复商家
        </el-button>
        <template v-else-if="pendingVenueAppeal">
          <el-tag type="warning" effect="dark">整改申诉审核中</el-tag>
          <el-button plain @click="router.push('/merchant/appeals')">查看申诉记录</el-button>
        </template>
        <template v-else>
          <el-button type="danger" @click="appealDialogVisible = true">
            提交整改申诉
          </el-button>
          <el-button plain @click="router.push('/merchant/appeals')">申诉记录</el-button>
        </template>
      </div>
    </section>

    <el-alert
      v-else-if="venue?.reviewStatus === 'REJECTED' && venue?.statusReason"
      type="warning"
      :closable="false"
      show-icon
      :title="`场馆审核未通过原因：${venue.statusReason}，请点击右上角「编辑场馆信息」修改资料并重新提交审核`"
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
      <el-tab-pane label="场地管理" name="courts">
        <section class="svp-surface-card courts-panel">
      <div class="panel-header">
        <div>
          <h2 class="panel-title">场地管理</h2>
          <p class="panel-subtitle">
            按运动项目自动递增分配 01、02 流水编号，点击新增即可一键创建场地
          </p>
        </div>

        <div class="panel-controls">
          <el-select v-model="statusFilter" style="width: 128px">
            <el-option label="全部状态" value="ALL" />
            <el-option label="启用中" value="ACTIVE" />
            <el-option label="已停用" value="DISABLED" />
          </el-select>

          <el-button :loading="loadingCourts" :icon="Refresh" @click="fetchCourts">
            刷新
          </el-button>

          <el-button
            v-if="singleDirectSport"
            type="primary"
            :icon="Plus"
            :loading="creatingCourt"
            :disabled="!canWriteCourts"
            @click="handleCreateCourt(singleDirectSport)"
          >
            新增{{ formatSportLabel(singleDirectSport) }}场地（{{ singleDirectNextCode }}号场）
          </el-button>

          <el-dropdown
            v-else
            trigger="click"
            :disabled="!canWriteCourts || creatingCourt || sportTabItems.length === 0"
            @command="handleDropdownCreate"
          >
            <el-button
              type="primary"
              :icon="Plus"
              :loading="creatingCourt"
              :disabled="!canWriteCourts"
            >
              <span>新增场地</span>
              <el-icon class="el-icon--right"><ArrowDown /></el-icon>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item
                  v-for="item in sportTabItems"
                  :key="item.value"
                  :command="item.value"
                >
                  新增{{ item.label }}场地（自动编号 {{ item.nextCode }}）
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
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
            courts.length === 0 ? '该场馆暂未添加任何场地' : '当前筛选条件下暂无场地'
          "
        >
          <el-button
            v-if="singleDirectSport && canWriteCourts"
            type="primary"
            :icon="Plus"
            :loading="creatingCourt"
            @click="handleCreateCourt(singleDirectSport)"
          >
            立即新增{{ formatSportLabel(singleDirectSport) }} {{ singleDirectNextCode }}号场
          </el-button>
        </el-empty>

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

            <div class="court-card-actions">
              <el-button
                link
                type="primary"
                :disabled="!canWriteCourts"
                @click="openEditCourtDialog(court)"
              >
                编辑编号/项目
              </el-button>
              <el-button
                link
                :type="court.courtStatus === 'ACTIVE' ? 'warning' : 'success'"
                :disabled="!canWriteCourts"
                :loading="statusUpdatingCourtId === court.courtId"
                @click="toggleCourtStatus(court)"
              >
                {{ court.courtStatus === 'ACTIVE' ? '停用' : '启用' }}
              </el-button>
            </div>
          </article>
        </div>
      </div>
    </section>
      </el-tab-pane>

      <el-tab-pane label="营业排期" name="schedules" lazy>
        <VenueSchedulePanel
          v-if="venue"
          :venue="venue"
          :readonly="isForcedOffline || isMerchantDisabled"
        />
      </el-tab-pane>

      <el-tab-pane label="价格规则" name="pricing" lazy>
        <VenuePricingPanel
          v-if="venue"
          :venue="venue"
          :courts="courts"
          :readonly="isForcedOffline || isMerchantDisabled"
        />
      </el-tab-pane>
    </el-tabs>

    <VenueFormDialog
      v-model="venueEditDialogVisible"
      :venue="venue"
      @success="refreshAll"
    />

    <el-dialog
      v-model="courtEditDialogVisible"
      title="编辑场地"
      width="420px"
      :close-on-click-modal="false"
      :close-on-press-escape="!courtEditSubmitting"
      :show-close="!courtEditSubmitting"
      destroy-on-close
    >
      <el-alert
        v-if="courtEditError"
        type="error"
        :title="courtEditError"
        show-icon
        :closable="false"
        class="dialog-alert"
      />

      <el-form
        ref="courtEditFormRef"
        :model="courtEditForm"
        :rules="courtEditRules"
        label-position="top"
        require-asterisk-position="right"
      >
        <el-form-item label="运动类型" prop="sportType">
          <el-select
            v-model="courtEditForm.sportType"
            placeholder="请选择运动类型"
            style="width: 100%"
          >
            <el-option
              v-for="item in sportTabItems"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>

        <el-form-item
          label="场地编号（留空则在切换项目时自动顺延分配）"
          prop="courtCode"
        >
          <el-input
            v-model="courtEditForm.courtCode"
            maxlength="48"
            placeholder="例如：01；留空自动顺延分配"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="courtEditSubmitting" @click="courtEditDialogVisible = false">
            取消
          </el-button>
          <el-button type="primary" :loading="courtEditSubmitting" @click="submitCourtEdit">
            保存修改
          </el-button>
        </div>
      </template>
    </el-dialog>

    <GovernanceAppealDialog
      v-model="appealDialogVisible"
      target-type="VENUE"
      :target-name="venue?.venueName || ''"
      :venue-id="venue?.venueId ?? null"
      :governance-reason="venue?.statusReason ?? null"
      :default-contact-name="merchantStore.profile?.contactName"
      :default-contact-phone="venue?.contactPhone || merchantStore.profile?.contactPhone"
      @submitted="fetchPendingVenueAppeal"
    />
  </div>
</template>

<style scoped>
.venue-workspace-page {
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
  min-height: 180px;
}

.courts-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(228px, 1fr));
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
  transition:
    border-color var(--svp-duration-fast) var(--svp-ease),
    box-shadow var(--svp-duration-fast) var(--svp-ease);
}

.court-card:hover {
  border-color: var(--svp-border-strong);
  box-shadow: var(--svp-shadow-sm);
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

.court-card-actions {
  padding-top: 12px;
  border-top: 1px dashed var(--svp-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.dialog-alert {
  margin-bottom: 16px;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

.forced-offline-card {
  padding: 16px 20px;
  border-radius: var(--svp-radius-lg);
  background: var(--svp-danger-bg);
  border: 1px solid var(--svp-danger-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.forced-offline-main {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  flex: 1;
  min-width: 260px;
}

.forced-offline-icon {
  width: 36px;
  height: 36px;
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-card);
  border: 1px solid var(--svp-danger-border);
  color: var(--svp-danger);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  flex-shrink: 0;
}

.forced-offline-copy {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.forced-offline-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-danger-text);
}

.forced-offline-reason {
  margin: 0;
  font-size: 13px;
  font-weight: 500;
  color: var(--svp-danger);
}

.forced-offline-desc {
  margin: 0;
  font-size: 12px;
  color: var(--svp-danger-text);
  line-height: 1.5;
}

.forced-offline-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

@media (max-width: 900px) {
  .stats-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>

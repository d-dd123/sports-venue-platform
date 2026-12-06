<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { Refresh } from '@element-plus/icons-vue';
import { appealApi } from '@/api/appeal';
import { venueApi } from '@/api/venue';
import GovernanceAppealDialog from '@/components/merchant/GovernanceAppealDialog.vue';
import { useMerchantStore } from '@/stores/merchant';
import { isApiRequestError } from '@/types/api';
import {
  getAppealStatusLabel,
  getAppealStatusTagType,
  getAppealTargetTypeLabel,
  type AppealStatus,
  type AppealTargetType,
  type GovernanceAppealSummary,
} from '@/types/appeal';
import type { VenueSummary } from '@/types/venue';

const router = useRouter();
const merchantStore = useMerchantStore();

const loading = ref(false);
const loadingVenues = ref(false);
const items = ref<GovernanceAppealSummary[]>([]);
const page = ref(1);
const pageSize = ref(10);
const total = ref(0);
const targetTypeFilter = ref<AppealTargetType | ''>('');
const statusFilter = ref<AppealStatus | ''>('');

const forcedOfflineVenues = ref<VenueSummary[]>([]);
const pendingTargetKeys = ref<Set<string>>(new Set());

const appealDialogVisible = ref(false);
const dialogTargetType = ref<AppealTargetType>('MERCHANT');
const dialogTargetName = ref('');
const dialogVenueId = ref<string | null>(null);
const dialogGovernanceReason = ref<string | null>(null);

const isMerchantDisabled = computed(() => merchantStore.isDisabled);
const hasPendingMerchantAppeal = computed(() =>
  pendingTargetKeys.value.has(`MERCHANT:${merchantStore.profile?.merchantId ?? ''}`),
);

function formatDateTime(value?: string | null): string {
  if (!value) {
    return '-';
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

function buildTargetKey(targetType: AppealTargetType, targetId: string): string {
  return `${targetType}:${targetId}`;
}

async function fetchPendingTargetKeys(): Promise<void> {
  try {
    const res = await appealApi.listMyAppeals({
      status: 'PENDING',
      page: 1,
      pageSize: 100,
    });
    pendingTargetKeys.value = new Set(
      res.items.map((item) => buildTargetKey(item.targetType, item.targetId)),
    );
  } catch {
    pendingTargetKeys.value = new Set();
  }
}

async function fetchForcedOfflineVenues(): Promise<void> {
  loadingVenues.value = true;
  try {
    const collected: VenueSummary[] = [];
    let currentPage = 1;
    while (true) {
      const result = await venueApi.listMyVenues({ page: currentPage, pageSize: 100 });
      collected.push(
        ...result.items.filter((venue) => venue.venueStatus === 'FORCED_OFFLINE'),
      );
      if (currentPage * result.pageSize >= result.total || result.items.length === 0) {
        break;
      }
      currentPage += 1;
    }
    forcedOfflineVenues.value = collected;
  } catch {
    forcedOfflineVenues.value = [];
  } finally {
    loadingVenues.value = false;
  }
}

async function fetchAppeals(): Promise<void> {
  loading.value = true;
  try {
    const result = await appealApi.listMyAppeals({
      page: page.value,
      pageSize: pageSize.value,
      targetType: targetTypeFilter.value,
      status: statusFilter.value,
    });
    items.value = result.items;
    total.value = result.total;
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载申诉记录失败');
  } finally {
    loading.value = false;
  }
}

async function refreshAll(): Promise<void> {
  await Promise.all([
    merchantStore.fetchMyMerchant(true),
    fetchForcedOfflineVenues(),
    fetchPendingTargetKeys(),
    fetchAppeals(),
  ]);
}

function handleFilterChange(): void {
  page.value = 1;
  void fetchAppeals();
}

function openMerchantAppeal(): void {
  if (!merchantStore.profile) {
    return;
  }
  dialogTargetType.value = 'MERCHANT';
  dialogTargetName.value = merchantStore.profile.businessName;
  dialogVenueId.value = null;
  dialogGovernanceReason.value = merchantStore.profile.reviewReason ?? null;
  appealDialogVisible.value = true;
}

function openVenueAppeal(venue: VenueSummary): void {
  dialogTargetType.value = 'VENUE';
  dialogTargetName.value = venue.venueName;
  dialogVenueId.value = venue.venueId;
  dialogGovernanceReason.value = venue.statusReason ?? null;
  appealDialogVisible.value = true;
}

function canResubmitRejected(row: GovernanceAppealSummary): boolean {
  if (row.appealStatus !== 'REJECTED') {
    return false;
  }
  if (pendingTargetKeys.value.has(buildTargetKey(row.targetType, row.targetId))) {
    return false;
  }
  if (row.targetType === 'MERCHANT') {
    return isMerchantDisabled.value;
  }
  if (isMerchantDisabled.value) {
    return false;
  }
  return forcedOfflineVenues.value.some((v) => v.venueId === row.venueId);
}

function handleResubmitRejected(row: GovernanceAppealSummary): void {
  if (row.targetType === 'MERCHANT') {
    openMerchantAppeal();
    return;
  }
  const venue = forcedOfflineVenues.value.find((v) => v.venueId === row.venueId);
  if (venue) {
    openVenueAppeal(venue);
  }
}

function handleAppealSubmitted(): void {
  void refreshAll();
}

onMounted(() => {
  void refreshAll();
});
</script>

<template>
  <div class="merchant-appeal-page">
    <section class="svp-surface-card overview-card">
      <div class="overview-header">
        <div>
          <h1 class="page-heading">治理申诉记录</h1>
          <p class="page-subheading">
            商家主体停用或场馆被强制下架后，可在此核对治理原因并提交整改申诉
          </p>
        </div>
        <el-button :loading="loading" :icon="Refresh" @click="refreshAll">刷新</el-button>
      </div>

      <div class="governance-cards">
        <article class="gov-item" :class="{ 'is-alert': isMerchantDisabled }">
          <div class="gov-item-head">
            <span class="gov-label">商家主体状态</span>
            <el-tag :type="isMerchantDisabled ? 'danger' : 'success'" size="small">
              {{ isMerchantDisabled ? '已停用（只读）' : '正常营业' }}
            </el-tag>
          </div>
          <div class="gov-title">
            {{ merchantStore.profile?.businessName || '当前认证商家' }}
          </div>
          <p v-if="isMerchantDisabled" class="gov-reason">
            停用原因：{{ merchantStore.disableReason || '平台治理停用' }}
          </p>
          <p v-else class="gov-desc">商家主体状态正常，可直接针对名下强制下架场馆提交整改申诉</p>
          <div v-if="isMerchantDisabled" class="gov-actions">
            <el-tag v-if="hasPendingMerchantAppeal" type="warning" effect="light">
              商家恢复申诉审核中
            </el-tag>
            <el-button v-else type="danger" size="small" @click="openMerchantAppeal">
              提交恢复申诉
            </el-button>
          </div>
        </article>

        <article
          v-for="venue in forcedOfflineVenues"
          :key="venue.venueId"
          class="gov-item is-alert"
        >
          <div class="gov-item-head">
            <span class="gov-label">强制下架场馆</span>
            <el-tag type="danger" size="small">平台强制下架</el-tag>
          </div>
          <div class="gov-title">{{ venue.venueName }}</div>
          <p class="gov-reason">
            下架原因：{{ venue.statusReason || '平台已强制下架，请完成整改后提交申诉' }}
          </p>
          <div class="gov-actions">
            <el-tag v-if="isMerchantDisabled" type="info" effect="light">
              请先申诉恢复商家主体
            </el-tag>
            <el-tag
              v-else-if="pendingTargetKeys.has(buildTargetKey('VENUE', venue.venueId))"
              type="warning"
              effect="light"
            >
              整改申诉审核中
            </el-tag>
            <el-button v-else type="danger" size="small" @click="openVenueAppeal(venue)">
              提交整改申诉
            </el-button>
            <el-button
              size="small"
              plain
              @click="router.push(`/merchant/venues/${venue.venueId}`)"
            >
              查看场馆
            </el-button>
          </div>
        </article>
      </div>
    </section>

    <section class="svp-surface-card table-card">
      <div class="table-toolbar">
        <div class="filters">
          <el-select
            v-model="targetTypeFilter"
            clearable
            placeholder="全部申诉类型"
            style="width: 168px"
            @change="handleFilterChange"
          >
            <el-option label="商家主体停用申诉" value="MERCHANT" />
            <el-option label="场馆强制下架申诉" value="VENUE" />
          </el-select>

          <el-select
            v-model="statusFilter"
            clearable
            placeholder="全部申诉状态"
            style="width: 160px"
            @change="handleFilterChange"
          >
            <el-option label="待审核" value="PENDING" />
            <el-option label="已通过" value="APPROVED" />
            <el-option label="已驳回" value="REJECTED" />
            <el-option label="已自动关闭" value="CLOSED" />
          </el-select>
        </div>
      </div>

      <el-table v-loading="loading" :data="items" stripe style="width: 100%">
        <el-table-column label="申诉对象" min-width="190">
          <template #default="{ row }">
            <div class="target-cell">
              <el-tag size="small" effect="plain">
                {{ getAppealTargetTypeLabel(row.targetType) }}
              </el-tag>
              <strong class="target-name">{{ row.targetName || '-' }}</strong>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="治理原因与整改说明" min-width="280">
          <template #default="{ row }">
            <div class="content-cell">
              <div v-if="row.reasonSnapshot" class="reason-snapshot">
                治理原因：{{ row.reasonSnapshot }}
              </div>
              <div class="appeal-text">{{ row.appealContent }}</div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="审核状态" width="120">
          <template #default="{ row }">
            <el-tag :type="getAppealStatusTagType(row.appealStatus)" size="small" effect="light">
              {{ getAppealStatusLabel(row.appealStatus) }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="平台处理说明" min-width="200">
          <template #default="{ row }">
            <div v-if="row.reviewReason" class="review-cell">
              <div>{{ row.reviewReason }}</div>
              <div class="time-sub">{{ formatDateTime(row.reviewedAt) }}</div>
            </div>
            <span v-else class="muted-text">等待平台处理</span>
          </template>
        </el-table-column>

        <el-table-column label="提交时间" width="165">
          <template #default="{ row }">
            <span class="time-text">{{ formatDateTime(row.createdAt) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="160" align="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button
                v-if="canResubmitRejected(row as GovernanceAppealSummary)"
                link
                type="primary"
                @click="handleResubmitRejected(row as GovernanceAppealSummary)"
              >
                重新申诉
              </el-button>
              <el-button
                v-if="row.venueId"
                link
                type="primary"
                @click="router.push(`/merchant/venues/${row.venueId}`)"
              >
                查看场馆
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty description="暂无治理申诉记录" />
        </template>
      </el-table>

      <div v-if="total > 0" class="pagination-wrap">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="total, sizes, prev, pager, next"
          @current-change="fetchAppeals"
          @size-change="handleFilterChange"
        />
      </div>
    </section>

    <GovernanceAppealDialog
      v-model="appealDialogVisible"
      :target-type="dialogTargetType"
      :target-name="dialogTargetName"
      :venue-id="dialogVenueId"
      :governance-reason="dialogGovernanceReason"
      :default-contact-name="merchantStore.profile?.contactName"
      :default-contact-phone="merchantStore.profile?.contactPhone"
      @submitted="handleAppealSubmitted"
    />
  </div>
</template>

<style scoped>
.merchant-appeal-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.overview-card,
.table-card {
  padding: 20px 24px;
}

.overview-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.page-heading {
  margin: 0;
  font-size: 20px;
  font-weight: 700;
  color: var(--svp-ink);
  letter-spacing: -0.01em;
}

.page-subheading {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--svp-text-muted);
}

.governance-cards {
  margin-top: 16px;
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 16px;
}

.gov-item {
  padding: 16px;
  border-radius: var(--svp-radius-lg);
  border: 1px solid var(--svp-border);
  background: var(--svp-bg-page);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.gov-item.is-alert {
  background: var(--svp-danger-bg);
  border-color: var(--svp-danger-border);
}

.gov-item-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.gov-label {
  font-size: 12px;
  color: var(--svp-text-secondary);
  font-weight: 600;
}

.gov-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.gov-reason {
  margin: 0;
  font-size: 12px;
  color: var(--svp-danger-text);
  line-height: 1.5;
}

.gov-desc {
  margin: 0;
  font-size: 12px;
  color: var(--svp-text-secondary);
  line-height: 1.5;
}

.gov-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 4px;
}

.table-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}

.filters {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
}

.target-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
}

.target-name {
  font-size: 13px;
  color: var(--svp-text-primary);
}

.content-cell {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.reason-snapshot {
  font-size: 12px;
  color: var(--svp-danger-text);
}

.appeal-text {
  font-size: 13px;
  color: var(--svp-text-primary);
  line-height: 1.5;
}

.review-cell {
  font-size: 13px;
  color: var(--svp-text-primary);
}

.time-sub,
.time-text,
.muted-text {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.row-actions {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

.pagination-wrap {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>

<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Plus, Refresh } from '@element-plus/icons-vue';
import { venueApi } from '@/api/venue';
import VenueFormDialog from '@/components/merchant/VenueFormDialog.vue';
import { isApiRequestError } from '@/types/api';
import {
  SPORT_TYPE_LABEL_MAP,
  type MerchantVenueTargetStatus,
  type SportType,
  type VenueReviewStatus,
  type VenueStatus,
  type VenueSummary,
} from '@/types/venue';

const loading = ref(false);
const items = ref<VenueSummary[]>([]);
const page = ref(1);
const pageSize = ref(10);
const total = ref(0);

const formDialogVisible = ref(false);
const editingVenue = ref<VenueSummary | null>(null);
const statusUpdatingId = ref<string | null>(null);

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

const targetStatusLabelMap: Record<MerchantVenueTargetStatus, string> = {
  OPEN: '开启营业',
  PAUSED: '暂停营业',
  OFFLINE: '下架场馆',
};

function formatDateTime(value?: string | null): string {
  if (!value) {
    return '-';
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

function formatLocation(row: VenueSummary): string {
  return [row.province, row.city, row.district].filter(Boolean).join(' / ');
}

function formatSportLabel(sport: SportType): string {
  return SPORT_TYPE_LABEL_MAP[sport] ?? sport;
}

async function fetchVenues(): Promise<void> {
  loading.value = true;
  try {
    const result = await venueApi.listMyVenues({
      page: page.value,
      pageSize: pageSize.value,
    });
    items.value = result.items;
    total.value = result.total;
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载场馆列表失败');
  } finally {
    loading.value = false;
  }
}

function handleSizeChange(): void {
  page.value = 1;
  void fetchVenues();
}

function openCreateDialog(): void {
  editingVenue.value = null;
  formDialogVisible.value = true;
}

function openEditDialog(row: VenueSummary): void {
  editingVenue.value = row;
  formDialogVisible.value = true;
}

async function handleStatusAction(
  row: VenueSummary,
  targetStatus: MerchantVenueTargetStatus,
): Promise<void> {
  const actionText = targetStatusLabelMap[targetStatus];
  try {
    await ElMessageBox.confirm(`确认将场馆「${row.venueName}」切换为「${actionText}」吗？`, '确认状态变更', {
      confirmButtonText: '确认',
      cancelButtonText: '取消',
      type: targetStatus === 'OFFLINE' ? 'warning' : 'info',
    });
  } catch {
    return;
  }

  statusUpdatingId.value = row.venueId;
  try {
    await venueApi.updateVenueStatus(row.venueId, { venueStatus: targetStatus });
    ElMessage.success(`已切换为${actionText}`);
    await fetchVenues();
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '更新场馆状态失败');
  } finally {
    statusUpdatingId.value = null;
  }
}

onMounted(() => {
  void fetchVenues();
});
</script>

<template>
  <div class="merchant-venue-page">
    <section class="svp-card toolbar-card">
      <div>
        <h1 class="page-heading">商家中心 · 场馆管理</h1>
        <p class="page-subheading">
          维护名下运动场馆信息、支持的运动项目及上下架营业状态
        </p>
      </div>

      <div class="toolbar-actions">
        <el-button :loading="loading" :icon="Refresh" @click="fetchVenues">刷新</el-button>
        <el-button type="primary" :icon="Plus" @click="openCreateDialog">新增场馆</el-button>
      </div>
    </section>

    <section class="svp-card table-card">
      <el-table v-loading="loading" :data="items" stripe style="width: 100%">
        <el-table-column prop="venueId" label="场馆 ID" width="185">
          <template #default="{ row }">
            <span class="mono-text">{{ row.venueId }}</span>
          </template>
        </el-table-column>

        <el-table-column label="场馆名称与地址" min-width="230">
          <template #default="{ row }">
            <div class="venue-main">
              <div class="venue-name">{{ row.venueName }}</div>
              <div class="venue-addr">{{ formatLocation(row as VenueSummary) }} · {{ row.address }}</div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="运动项目" min-width="160">
          <template #default="{ row }">
            <div class="sport-tags">
              <el-tag
                v-for="sport in row.sportTypes"
                :key="sport"
                size="small"
                effect="plain"
              >
                {{ formatSportLabel(sport as SportType) }}
              </el-tag>
            </div>
          </template>
        </el-table-column>

        <el-table-column prop="contactPhone" label="联系电话" width="135">
          <template #default="{ row }">
            <span class="mono-text">{{ row.contactPhone }}</span>
          </template>
        </el-table-column>

        <el-table-column label="审核状态" width="105">
          <template #default="{ row }">
            <el-tag
              size="small"
              :type="reviewStatusMeta[row.reviewStatus as VenueReviewStatus]?.type ?? 'info'"
              effect="light"
            >
              {{ reviewStatusMeta[row.reviewStatus as VenueReviewStatus]?.label ?? row.reviewStatus }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="运营状态" width="125">
          <template #default="{ row }">
            <el-tag
              size="small"
              :type="venueStatusMeta[row.venueStatus as VenueStatus]?.type ?? 'info'"
              effect="light"
            >
              {{ venueStatusMeta[row.venueStatus as VenueStatus]?.label ?? row.venueStatus }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="更新时间" width="170">
          <template #default="{ row }">
            <span class="time-text">{{ formatDateTime(row.updatedAt) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button link type="primary" @click="openEditDialog(row as VenueSummary)">
                编辑
              </el-button>

              <template v-if="row.venueStatus === 'FORCED_OFFLINE'">
                <span class="forced-tip">需平台恢复</span>
              </template>
              <template v-else-if="row.reviewStatus === 'APPROVED'">
                <el-button
                  v-if="row.venueStatus !== 'OPEN'"
                  link
                  type="success"
                  :loading="statusUpdatingId === row.venueId"
                  @click="handleStatusAction(row as VenueSummary, 'OPEN')"
                >
                  开启营业
                </el-button>
                <el-button
                  v-if="row.venueStatus === 'OPEN'"
                  link
                  type="warning"
                  :loading="statusUpdatingId === row.venueId"
                  @click="handleStatusAction(row as VenueSummary, 'PAUSED')"
                >
                  暂停营业
                </el-button>
                <el-button
                  v-if="row.venueStatus !== 'OFFLINE'"
                  link
                  type="info"
                  :loading="statusUpdatingId === row.venueId"
                  @click="handleStatusAction(row as VenueSummary, 'OFFLINE')"
                >
                  下架
                </el-button>
              </template>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrap">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="total, sizes, prev, pager, next"
          @current-change="fetchVenues"
          @size-change="handleSizeChange"
        />
      </div>
    </section>

    <VenueFormDialog
      v-model="formDialogVisible"
      :venue="editingVenue"
      @success="fetchVenues"
    />
  </div>
</template>

<style scoped>
.merchant-venue-page {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.toolbar-card {
  padding: 20px 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.page-heading {
  margin: 0;
  font-size: 17px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.page-subheading {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--svp-text-muted);
}

.toolbar-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.table-card {
  padding: 16px 20px;
}

.venue-main {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.venue-name {
  font-weight: 500;
  color: var(--svp-text-primary);
}

.venue-addr {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.sport-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.row-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.forced-tip {
  font-size: 12px;
  color: var(--el-color-danger);
}

.time-text {
  font-size: 12.5px;
  color: var(--svp-text-muted);
}

.pagination-wrap {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>

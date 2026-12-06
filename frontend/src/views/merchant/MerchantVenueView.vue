<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { Plus, Refresh } from '@element-plus/icons-vue';
import { venueApi } from '@/api/venue';
import GovernanceAppealDialog from '@/components/merchant/GovernanceAppealDialog.vue';
import VenueFormDialog from '@/components/merchant/VenueFormDialog.vue';
import { useMerchantStore } from '@/stores/merchant';
import { isApiRequestError } from '@/types/api';
import {
  SPORT_TYPE_LABEL_MAP,
  type SportType,
  type VenueReviewStatus,
  type VenueStatus,
  type VenueSummary,
} from '@/types/venue';

const router = useRouter();
const merchantStore = useMerchantStore();

const isMerchantDisabled = computed(() => merchantStore.isDisabled);

const loading = ref(false);
const items = ref<VenueSummary[]>([]);
const page = ref(1);
const pageSize = ref(10);
const total = ref(0);

const formDialogVisible = ref(false);
const appealDialogVisible = ref(false);
const appealTargetVenue = ref<VenueSummary | null>(null);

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
  if (isMerchantDisabled.value) {
    return;
  }
  formDialogVisible.value = true;
}

function openVenueAppealDialog(row: VenueSummary): void {
  appealTargetVenue.value = row;
  appealDialogVisible.value = true;
}

function goToVenueDetail(row: VenueSummary): void {
  void router.push(`/merchant/venues/${row.venueId}`);
}

onMounted(() => {
  void merchantStore.fetchMyMerchant();
  void fetchVenues();
});
</script>

<template>
  <div class="merchant-venue-page">
    <section class="svp-surface-card toolbar-card">
      <div>
        <h1 class="page-heading">场馆管理</h1>
        <p class="page-subheading">
          维护名下场馆资料、营业状态与场地排期配置
        </p>
      </div>

      <div class="toolbar-actions">
        <el-button :loading="loading" :icon="Refresh" @click="fetchVenues">刷新</el-button>
        <el-button
          type="primary"
          :icon="Plus"
          :disabled="isMerchantDisabled"
          @click="openCreateDialog"
        >
          新增场馆
        </el-button>
      </div>
    </section>

    <section class="svp-surface-card table-card">
      <el-table v-loading="loading" :data="items" stripe style="width: 100%">
        <el-table-column label="场馆名称与地址" min-width="230">
          <template #default="{ row }">
            <div class="venue-main">
              <button
                type="button"
                class="venue-name-link"
                @click="goToVenueDetail(row as VenueSummary)"
              >
                {{ row.venueName }}
              </button>
              <div class="venue-addr">{{ formatLocation(row as VenueSummary) }} · {{ row.address }}</div>
              <div
                v-if="row.venueStatus === 'FORCED_OFFLINE' && row.statusReason"
                class="venue-governance-reason"
              >
                强下架原因：{{ row.statusReason }}
              </div>
              <div
                v-else-if="row.reviewStatus === 'REJECTED' && row.statusReason"
                class="venue-review-reason"
              >
                审核驳回原因：{{ row.statusReason }}
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="运动项目" min-width="180">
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

        <el-table-column label="审核状态" width="110">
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

        <el-table-column label="运营状态" width="130">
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

        <el-table-column label="操作" width="210" align="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button
                v-if="row.venueStatus === 'FORCED_OFFLINE' && !isMerchantDisabled"
                link
                type="warning"
                @click="openVenueAppealDialog(row as VenueSummary)"
              >
                整改申诉
              </el-button>
              <el-button
                link
                type="primary"
                @click="goToVenueDetail(row as VenueSummary)"
              >
                {{ isMerchantDisabled ? '查看详情' : '场馆管理' }}
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty description="暂未创建场馆，点击右上角「新增场馆」开始配置" />
        </template>
      </el-table>

      <div v-if="total > 0" class="pagination-wrap">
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
      :venue="null"
      @success="fetchVenues"
    />

    <GovernanceAppealDialog
      v-model="appealDialogVisible"
      target-type="VENUE"
      :target-name="appealTargetVenue?.venueName || ''"
      :venue-id="appealTargetVenue?.venueId ?? null"
      :governance-reason="appealTargetVenue?.statusReason ?? null"
      :default-contact-name="merchantStore.profile?.contactName"
      :default-contact-phone="appealTargetVenue?.contactPhone || merchantStore.profile?.contactPhone"
      @submitted="fetchVenues"
    />
  </div>
</template>

<style scoped>
.merchant-venue-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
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

.toolbar-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.row-actions {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

.venue-governance-reason {
  margin-top: 4px;
  font-size: 12px;
  color: var(--svp-danger);
  line-height: 1.5;
}

.venue-review-reason {
  margin-top: 4px;
  font-size: 12px;
  color: var(--svp-warning);
  line-height: 1.5;
}

.table-card {
  padding: 20px 24px;
}

.venue-main {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.venue-name-link {
  padding: 0;
  border: 0;
  background: transparent;
  font-family: inherit;
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-primary);
  text-align: left;
  cursor: pointer;
}

.venue-name-link:hover {
  text-decoration: underline;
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

.pagination-wrap {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>

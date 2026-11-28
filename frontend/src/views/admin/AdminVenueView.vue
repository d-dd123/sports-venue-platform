<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { Refresh } from '@element-plus/icons-vue';
import { venueApi } from '@/api/venue';
import { isApiRequestError } from '@/types/api';
import {
  SPORT_TYPE_LABEL_MAP,
  type SportType,
  type VenueReviewStatus,
  type VenueStatus,
  type VenueSummary,
} from '@/types/venue';

type AdminVenueActionMode = 'APPROVE' | 'REJECT' | 'FORCE_OFFLINE' | 'RESTORE';

const loading = ref(false);
const items = ref<VenueSummary[]>([]);
const page = ref(1);
const pageSize = ref(10);
const total = ref(0);
const reviewStatusFilter = ref<VenueReviewStatus | ''>('');
const venueStatusFilter = ref<VenueStatus | ''>('');

const actionDialogVisible = ref(false);
const actionSubmitting = ref(false);
const actionMode = ref<AdminVenueActionMode>('APPROVE');
const targetVenue = ref<VenueSummary | null>(null);
const actionFormRef = ref<FormInstance>();
const actionForm = reactive({
  reason: '',
});

const actionRules: FormRules<typeof actionForm> = {
  reason: [
    { required: true, message: '请输入审核或操作说明', trigger: ['blur', 'change'] },
    { max: 512, message: '说明长度不能超过 512 个字符', trigger: ['blur', 'change'] },
  ],
};

const reviewStatusOptions: Array<{ label: string; value: VenueReviewStatus | '' }> = [
  { label: '全部审核状态', value: '' },
  { label: '待审核', value: 'PENDING' },
  { label: '已通过', value: 'APPROVED' },
  { label: '已驳回', value: 'REJECTED' },
];

const venueStatusOptions: Array<{ label: string; value: VenueStatus | '' }> = [
  { label: '全部运营状态', value: '' },
  { label: '未上架', value: 'OFFLINE' },
  { label: '营业中', value: 'OPEN' },
  { label: '暂停营业', value: 'PAUSED' },
  { label: '平台强制下架', value: 'FORCED_OFFLINE' },
];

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

const actionTitleMap: Record<AdminVenueActionMode, string> = {
  APPROVE: '通过场馆审核',
  REJECT: '驳回场馆审核',
  FORCE_OFFLINE: '平台强制下架场馆',
  RESTORE: '恢复强下架场馆',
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

async function fetchList(): Promise<void> {
  loading.value = true;
  try {
    const result = await venueApi.listAdminVenues({
      page: page.value,
      pageSize: pageSize.value,
      reviewStatus: reviewStatusFilter.value,
      venueStatus: venueStatusFilter.value,
    });
    items.value = result.items;
    total.value = result.total;
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载场馆列表失败');
  } finally {
    loading.value = false;
  }
}

function handleFilterChange(): void {
  page.value = 1;
  void fetchList();
}

function openActionDialog(row: VenueSummary, mode: AdminVenueActionMode): void {
  targetVenue.value = row;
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
  if (actionSubmitting.value || !actionFormRef.value || !targetVenue.value) {
    return;
  }
  const valid = await actionFormRef.value.validate().catch(() => false);
  if (!valid) {
    return;
  }

  actionSubmitting.value = true;
  try {
    const venueId = targetVenue.value.venueId;
    const reason = actionForm.reason.trim();
    if (actionMode.value === 'APPROVE' || actionMode.value === 'REJECT') {
      await venueApi.reviewVenue(venueId, {
        decision: actionMode.value,
        reason,
      });
    } else if (actionMode.value === 'FORCE_OFFLINE') {
      await venueApi.forceOfflineVenue(venueId, { reason });
    } else {
      await venueApi.restoreVenue(venueId, { reason });
    }

    ElMessage.success('操作成功');
    actionDialogVisible.value = false;
    await fetchList();
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '操作失败，请稍后重试');
  } finally {
    actionSubmitting.value = false;
  }
}

onMounted(() => {
  void fetchList();
});
</script>

<template>
  <div class="admin-venue-page">
    <section class="svp-card toolbar-card">
      <div>
        <h2 class="page-heading">场馆审核与运营监管</h2>
        <p class="page-subheading">
          审核商家提交的新建或重审场馆，对违规场馆执行强制下架与恢复操作
        </p>
      </div>

      <div class="toolbar-actions">
        <el-select
          v-model="reviewStatusFilter"
          placeholder="审核状态"
          style="width: 148px"
          @change="handleFilterChange"
        >
          <el-option
            v-for="opt in reviewStatusOptions"
            :key="opt.label"
            :label="opt.label"
            :value="opt.value"
          />
        </el-select>

        <el-select
          v-model="venueStatusFilter"
          placeholder="运营状态"
          style="width: 158px"
          @change="handleFilterChange"
        >
          <el-option
            v-for="opt in venueStatusOptions"
            :key="opt.label"
            :label="opt.label"
            :value="opt.value"
          />
        </el-select>

        <el-button :loading="loading" :icon="Refresh" @click="fetchList">刷新</el-button>
      </div>
    </section>

    <section class="svp-card table-card">
      <el-table v-loading="loading" :data="items" stripe style="width: 100%">
        <el-table-column prop="venueId" label="场馆 ID" width="185">
          <template #default="{ row }">
            <span class="mono-text">{{ row.venueId }}</span>
          </template>
        </el-table-column>

        <el-table-column label="场馆名称与地址" min-width="220">
          <template #default="{ row }">
            <div class="venue-main">
              <div class="venue-name">{{ row.venueName }}</div>
              <div class="venue-addr">{{ formatLocation(row as VenueSummary) }} · {{ row.address }}</div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="所属商家" min-width="180">
          <template #default="{ row }">
            <div class="venue-main">
              <div class="venue-name">{{ row.merchantName || '-' }}</div>
              <div class="venue-addr mono-text">ID: {{ row.merchantId }}</div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="运动项目" min-width="150">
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

        <el-table-column prop="contactPhone" label="联系电话" width="130">
          <template #default="{ row }">
            <span class="mono-text">{{ row.contactPhone }}</span>
          </template>
        </el-table-column>

        <el-table-column label="审核状态" width="100">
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

        <el-table-column label="运营状态" width="120">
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

        <el-table-column label="更新时间" width="165">
          <template #default="{ row }">
            <span class="time-text">{{ formatDateTime(row.updatedAt) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <template v-if="row.reviewStatus === 'PENDING'">
                <el-button
                  link
                  type="primary"
                  @click="openActionDialog(row as VenueSummary, 'APPROVE')"
                >
                  通过
                </el-button>
                <el-button
                  link
                  type="danger"
                  @click="openActionDialog(row as VenueSummary, 'REJECT')"
                >
                  驳回
                </el-button>
              </template>

              <el-button
                v-if="row.venueStatus !== 'FORCED_OFFLINE'"
                link
                type="danger"
                @click="openActionDialog(row as VenueSummary, 'FORCE_OFFLINE')"
              >
                强制下架
              </el-button>

              <el-button
                v-else
                link
                type="success"
                @click="openActionDialog(row as VenueSummary, 'RESTORE')"
              >
                恢复上架
              </el-button>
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
          @current-change="fetchList"
          @size-change="handleFilterChange"
        />
      </div>
    </section>

    <el-dialog
      v-model="actionDialogVisible"
      :title="actionTitleMap[actionMode]"
      width="460px"
      :close-on-click-modal="false"
      :close-on-press-escape="!actionSubmitting"
      :show-close="!actionSubmitting"
      destroy-on-close
    >
      <div v-if="targetVenue" class="target-summary">
        <div><strong>场馆名称：</strong>{{ targetVenue.venueName }}</div>
        <div>
          <strong>所属商家：</strong>{{ targetVenue.merchantName || '-' }}（<span class="mono-text">{{
            targetVenue.merchantId
          }}</span
          >）
        </div>
        <div>
          <strong>所在区域：</strong>{{ formatLocation(targetVenue) }} · {{ targetVenue.address }}
        </div>
        <div>
          <strong>联系电话：</strong><span class="mono-text">{{ targetVenue.contactPhone }}</span>
        </div>
      </div>

      <el-form
        ref="actionFormRef"
        :model="actionForm"
        :rules="actionRules"
        label-position="top"
        require-asterisk-position="right"
      >
        <el-form-item label="审核/监管说明（写入审计日志）" prop="reason">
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
.admin-venue-page {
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
  flex-wrap: wrap;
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

.time-text {
  font-size: 12.5px;
  color: var(--svp-text-muted);
}

.pagination-wrap {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}

.target-summary {
  padding: 12px 14px;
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
  gap: 10px;
}
</style>

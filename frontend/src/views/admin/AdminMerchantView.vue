<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { Refresh } from '@element-plus/icons-vue';
import { merchantApi } from '@/api/merchant';
import { venueApi } from '@/api/venue';
import { isApiRequestError } from '@/types/api';
import type { MerchantApplication, MerchantStatus } from '@/types/merchant';
import {
  SPORT_TYPE_LABEL_MAP,
  type SportType,
  type VenueReviewStatus,
  type VenueStatus,
  type VenueSummary,
} from '@/types/venue';

type ActionMode = 'APPROVE' | 'REJECT' | 'DISABLE' | 'ENABLE';

const route = useRoute();
const router = useRouter();

const loading = ref(false);
const items = ref<MerchantApplication[]>([]);
const page = ref(1);
const pageSize = ref(10);
const total = ref(0);
const statusFilter = ref<MerchantStatus | ''>('');

const expandedMerchantIds = ref<string[]>([]);
const merchantVenuesMap = ref<Record<string, VenueSummary[]>>({});
const merchantVenuesLoading = ref<Record<string, boolean>>({});
const pendingVenueCounts = ref<Record<string, number>>({});

const actionDialogVisible = ref(false);
const actionSubmitting = ref(false);
const actionMode = ref<ActionMode>('APPROVE');
const targetMerchant = ref<MerchantApplication | null>(null);
const actionFormRef = ref<FormInstance>();
const actionForm = reactive({
  reason: '',
});

const actionRules: FormRules<typeof actionForm> = {
  reason: [
    { required: true, message: '请输入操作或审核说明', trigger: ['blur', 'change'] },
    { max: 512, message: '说明长度不能超过 512 个字符', trigger: ['blur', 'change'] },
  ],
};

const statusOptions: Array<{ label: string; value: MerchantStatus | '' }> = [
  { label: '全部状态', value: '' },
  { label: '待审核', value: 'PENDING' },
  { label: '已通过（营业中）', value: 'ACTIVE' },
  { label: '已驳回', value: 'REJECTED' },
  { label: '已停用', value: 'DISABLED' },
];

const statusMeta: Record<
  MerchantStatus,
  { label: string; type: 'warning' | 'success' | 'danger' | 'info' }
> = {
  PENDING: { label: '待审核', type: 'warning' },
  ACTIVE: { label: '正常营业', type: 'success' },
  REJECTED: { label: '已驳回', type: 'danger' },
  DISABLED: { label: '已停用', type: 'info' },
};

const venueReviewStatusMeta: Record<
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

const actionTitleMap: Record<ActionMode, string> = {
  APPROVE: '通过商家入驻申请',
  REJECT: '驳回商家入驻申请',
  DISABLE: '停用商家主体',
  ENABLE: '恢复启用商家主体',
};

function formatLocation(venue: VenueSummary): string {
  return [venue.province, venue.city, venue.district].filter(Boolean).join(' / ');
}

function formatSportLabel(sport: SportType): string {
  return SPORT_TYPE_LABEL_MAP[sport] ?? sport;
}

function hasVenueSection(status: MerchantStatus): boolean {
  return status === 'ACTIVE' || status === 'DISABLED';
}

async function fetchPendingVenueCounts(): Promise<void> {
  try {
    const res = await venueApi.listAdminVenues({
      reviewStatus: 'PENDING',
      page: 1,
      pageSize: 100,
    });
    const counts: Record<string, number> = {};
    for (const v of res.items) {
      counts[v.merchantId] = (counts[v.merchantId] ?? 0) + 1;
    }
    pendingVenueCounts.value = counts;
  } catch {
    // 汇总徽标加载失败不影响商家主列表使用
  }
}

async function fetchMerchantVenues(merchantId: string): Promise<void> {
  merchantVenuesLoading.value = { ...merchantVenuesLoading.value, [merchantId]: true };
  try {
    const res = await venueApi.listAdminVenues({
      merchantId,
      page: 1,
      pageSize: 100,
    });
    merchantVenuesMap.value = { ...merchantVenuesMap.value, [merchantId]: res.items };
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载该商家旗下场馆失败');
  } finally {
    merchantVenuesLoading.value = { ...merchantVenuesLoading.value, [merchantId]: false };
  }
}

async function fetchList(): Promise<void> {
  loading.value = true;
  try {
    const [result] = await Promise.all([
      merchantApi.listApplications({
        page: page.value,
        pageSize: pageSize.value,
        status: statusFilter.value,
      }),
      fetchPendingVenueCounts(),
    ]);
    items.value = result.items;
    total.value = result.total;

    const visibleIds = new Set(result.items.map((item) => item.merchantId));
    expandedMerchantIds.value = expandedMerchantIds.value.filter((id) => visibleIds.has(id));
    await Promise.all(expandedMerchantIds.value.map((id) => fetchMerchantVenues(id)));
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载商家列表失败');
  } finally {
    loading.value = false;
  }
}

function handleFilterChange(): void {
  page.value = 1;
  void fetchList();
}

function handleExpandChange(
  row: MerchantApplication,
  expandedOrRows: MerchantApplication[] | boolean,
): void {
  let nextIds: string[];
  if (Array.isArray(expandedOrRows)) {
    nextIds = expandedOrRows.map((item) => item.merchantId);
  } else if (expandedOrRows) {
    nextIds = expandedMerchantIds.value.includes(row.merchantId)
      ? expandedMerchantIds.value
      : [...expandedMerchantIds.value, row.merchantId];
  } else {
    nextIds = expandedMerchantIds.value.filter((id) => id !== row.merchantId);
  }
  expandedMerchantIds.value = nextIds;
  if (nextIds.includes(row.merchantId)) {
    void fetchMerchantVenues(row.merchantId);
  }
}

function toggleMerchantExpand(merchant: MerchantApplication): void {
  const id = merchant.merchantId;
  if (expandedMerchantIds.value.includes(id)) {
    expandedMerchantIds.value = expandedMerchantIds.value.filter((item) => item !== id);
  } else {
    expandedMerchantIds.value = [...expandedMerchantIds.value, id];
    void fetchMerchantVenues(id);
  }
}

function goToVenueDetail(venue: VenueSummary): void {
  void router.push({
    name: 'admin-venue-detail',
    params: { venueId: venue.venueId },
    query: { merchantId: venue.merchantId },
  });
}

function openActionDialog(row: MerchantApplication, mode: ActionMode): void {
  targetMerchant.value = row;
  actionMode.value = mode;
  actionForm.reason =
    mode === 'APPROVE'
      ? '审核通过，开通商家运营权限'
      : mode === 'ENABLE'
        ? '恢复商家主体正常运营'
        : '';
  actionDialogVisible.value = true;
}

async function submitAction(): Promise<void> {
  if (actionSubmitting.value || !actionFormRef.value || !targetMerchant.value) {
    return;
  }
  const valid = await actionFormRef.value.validate().catch(() => false);
  if (!valid) {
    return;
  }

  actionSubmitting.value = true;
  try {
    const merchantId = targetMerchant.value.merchantId;
    const reason = actionForm.reason.trim();
    if (actionMode.value === 'APPROVE' || actionMode.value === 'REJECT') {
      await merchantApi.reviewApplication(merchantId, {
        decision: actionMode.value,
        reason,
      });
    } else {
      await merchantApi.updateMerchantStatus(merchantId, {
        merchantStatus: actionMode.value === 'DISABLE' ? 'DISABLED' : 'ACTIVE',
        reason,
      });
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

onMounted(async () => {
  const focusMerchantId =
    typeof route.query.merchantId === 'string' ? route.query.merchantId.trim() : '';
  if (focusMerchantId) {
    expandedMerchantIds.value = [focusMerchantId];
  }
  await fetchList();
});
</script>

<template>
  <div class="admin-merchant-page">
    <section class="svp-surface-card toolbar-card">
      <div>
        <h1 class="page-heading">商家与场馆审核</h1>
        <p class="page-subheading">
          审核商家入驻与经营状态，展开商家行或进入「旗下场馆」审核管理场馆
        </p>
      </div>

      <div class="toolbar-actions">
        <el-select
          v-model="statusFilter"
          placeholder="筛选商家状态"
          style="width: 168px"
          @change="handleFilterChange"
        >
          <el-option
            v-for="opt in statusOptions"
            :key="opt.label"
            :label="opt.label"
            :value="opt.value"
          />
        </el-select>
        <el-button :loading="loading" :icon="Refresh" @click="fetchList">刷新</el-button>
      </div>
    </section>

    <section class="svp-surface-card table-card">
      <el-table
        v-loading="loading"
        :data="items"
        row-key="merchantId"
        :expand-row-keys="expandedMerchantIds"
        stripe
        style="width: 100%"
        @expand-change="handleExpandChange"
      >
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="nested-venues-panel">
              <div class="nested-header">
                <div class="nested-title">
                  <span>{{ row.businessName }} · 旗下场馆</span>
                  <span class="nested-count">
                    （共 {{ (merchantVenuesMap[row.merchantId] ?? []).length }} 家）
                  </span>
                </div>
                <el-button
                  link
                  type="primary"
                  :icon="Refresh"
                  :loading="Boolean(merchantVenuesLoading[row.merchantId])"
                  @click="fetchMerchantVenues(row.merchantId)"
                >
                  刷新场馆
                </el-button>
              </div>

              <div
                v-loading="Boolean(merchantVenuesLoading[row.merchantId])"
                class="nested-table-wrap"
              >
                <div
                  v-if="
                    !merchantVenuesLoading[row.merchantId] &&
                    (merchantVenuesMap[row.merchantId] ?? []).length === 0
                  "
                  class="nested-empty"
                >
                  {{
                    hasVenueSection(row.merchantStatus as MerchantStatus)
                      ? '该商家暂未创建任何场馆'
                      : '该商家尚未通过入驻审核，暂无场馆'
                  }}
                </div>

                <el-table
                  v-else
                  :data="merchantVenuesMap[row.merchantId] ?? []"
                  size="small"
                  border
                  style="width: 100%"
                >
                  <el-table-column label="场馆名称与地址" min-width="210">
                    <template #default="{ row: venue }">
                      <div class="venue-main">
                        <button
                          type="button"
                          class="venue-name-link"
                          @click="goToVenueDetail(venue as VenueSummary)"
                        >
                          {{ venue.venueName }}
                        </button>
                        <div class="venue-addr">
                          {{ formatLocation(venue as VenueSummary) }} · {{ venue.address }}
                        </div>
                      </div>
                    </template>
                  </el-table-column>

                  <el-table-column label="运动项目" min-width="150">
                    <template #default="{ row: venue }">
                      <div class="sport-tags">
                        <el-tag
                          v-for="sport in venue.sportTypes"
                          :key="sport"
                          size="small"
                          effect="plain"
                        >
                          {{ formatSportLabel(sport as SportType) }}
                        </el-tag>
                      </div>
                    </template>
                  </el-table-column>

                  <el-table-column label="审核状态" width="100">
                    <template #default="{ row: venue }">
                      <el-tag
                        size="small"
                        :type="
                          venueReviewStatusMeta[venue.reviewStatus as VenueReviewStatus]?.type ??
                          'info'
                        "
                        effect="light"
                      >
                        {{
                          venueReviewStatusMeta[venue.reviewStatus as VenueReviewStatus]?.label ??
                          venue.reviewStatus
                        }}
                      </el-tag>
                    </template>
                  </el-table-column>

                  <el-table-column label="运营状态" width="120">
                    <template #default="{ row: venue }">
                      <el-tag
                        size="small"
                        :type="venueStatusMeta[venue.venueStatus as VenueStatus]?.type ?? 'info'"
                        effect="light"
                      >
                        {{
                          venueStatusMeta[venue.venueStatus as VenueStatus]?.label ??
                          venue.venueStatus
                        }}
                      </el-tag>
                    </template>
                  </el-table-column>

                  <el-table-column label="操作" width="115" align="right">
                    <template #default="{ row: venue }">
                      <el-button
                        type="primary"
                        size="small"
                        plain
                        @click="goToVenueDetail(venue as VenueSummary)"
                      >
                        场馆管理
                      </el-button>
                    </template>
                  </el-table-column>
                </el-table>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="经营主体" min-width="200">
          <template #default="{ row }">
            <div class="merchant-main">
              <div class="merchant-name">{{ row.businessName }}</div>
              <div class="merchant-sub mono-text">ID: {{ row.merchantId }}</div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="联系人" min-width="150">
          <template #default="{ row }">
            <div class="merchant-main">
              <div>{{ row.contactName }}</div>
              <div class="merchant-sub mono-text">{{ row.contactPhone }}</div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="160">
          <template #default="{ row }">
            <div class="status-cell">
              <el-tag
                size="small"
                :type="statusMeta[row.merchantStatus as MerchantStatus]?.type ?? 'info'"
                effect="light"
              >
                {{ statusMeta[row.merchantStatus as MerchantStatus]?.label ?? row.merchantStatus }}
              </el-tag>
              <el-tag
                v-if="(pendingVenueCounts[row.merchantId] ?? 0) > 0"
                size="small"
                type="warning"
                effect="plain"
              >
                待审场馆 {{ pendingVenueCounts[row.merchantId] }}
              </el-tag>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="审核/状态说明" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="reason-text">{{ row.reviewReason || '-' }}</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="210" align="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button
                v-if="hasVenueSection(row.merchantStatus as MerchantStatus)"
                link
                type="primary"
                @click="toggleMerchantExpand(row as MerchantApplication)"
              >
                {{ expandedMerchantIds.includes(row.merchantId) ? '收起场馆' : '旗下场馆' }}
              </el-button>

              <template v-if="row.merchantStatus === 'PENDING'">
                <el-button
                  link
                  type="primary"
                  @click="openActionDialog(row as MerchantApplication, 'APPROVE')"
                >
                  通过
                </el-button>
                <el-button
                  link
                  type="danger"
                  @click="openActionDialog(row as MerchantApplication, 'REJECT')"
                >
                  驳回
                </el-button>
              </template>
              <template v-else-if="row.merchantStatus === 'ACTIVE'">
                <el-button
                  link
                  type="danger"
                  @click="openActionDialog(row as MerchantApplication, 'DISABLE')"
                >
                  停用
                </el-button>
              </template>
              <template v-else-if="row.merchantStatus === 'DISABLED'">
                <el-button
                  link
                  type="success"
                  @click="openActionDialog(row as MerchantApplication, 'ENABLE')"
                >
                  恢复启用
                </el-button>
              </template>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty description="暂无符合条件的商家记录" />
        </template>
      </el-table>

      <div v-if="total > 0" class="pagination-wrap">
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
      width="440px"
      :close-on-click-modal="false"
      :close-on-press-escape="!actionSubmitting"
      :show-close="!actionSubmitting"
      destroy-on-close
    >
      <div v-if="targetMerchant" class="target-summary">
        <div><strong>经营主体：</strong>{{ targetMerchant.businessName }}</div>
        <div>
          <strong>联系人：</strong>{{ targetMerchant.contactName }}（<span class="mono-text">{{
            targetMerchant.contactPhone
          }}</span
          >）
        </div>
      </div>

      <el-form
        ref="actionFormRef"
        :model="actionForm"
        :rules="actionRules"
        label-position="top"
        require-asterisk-position="right"
      >
        <el-form-item label="审核/操作说明" prop="reason">
          <el-input
            v-model="actionForm.reason"
            type="textarea"
            :rows="3"
            maxlength="512"
            show-word-limit
            placeholder="请输入审核意见或状态变更原因"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="actionSubmitting" @click="actionDialogVisible = false">
            取消
          </el-button>
          <el-button
            :type="actionMode === 'REJECT' || actionMode === 'DISABLE' ? 'danger' : 'primary'"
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
.admin-merchant-page {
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
  gap: 12px;
}

.table-card {
  padding: 20px 24px;
}

.merchant-main {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.merchant-name {
  font-weight: 600;
  color: var(--svp-text-primary);
}

.merchant-sub {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.status-cell {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.reason-text {
  font-size: 13px;
  color: var(--svp-text-secondary);
}

.row-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
}

.nested-venues-panel {
  padding: 16px 20px;
  background-color: var(--svp-bg-subtle);
  border-radius: var(--svp-radius-md);
  margin: 4px 12px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.nested-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.nested-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.nested-count {
  font-weight: 400;
  color: var(--svp-text-muted);
}

.nested-table-wrap {
  min-height: 44px;
}

.nested-empty {
  padding: 16px;
  text-align: center;
  font-size: 13px;
  color: var(--svp-text-muted);
  background: var(--svp-bg-card);
  border: 1px dashed var(--svp-border);
  border-radius: var(--svp-radius-sm);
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
</style>

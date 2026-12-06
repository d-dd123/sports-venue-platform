<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { Refresh } from '@element-plus/icons-vue';
import { appealApi } from '@/api/appeal';
import { isApiRequestError } from '@/types/api';
import {
  getAppealStatusLabel,
  getAppealStatusTagType,
  getAppealTargetTypeLabel,
  type AppealReviewDecision,
  type AppealStatus,
  type AppealTargetType,
  type GovernanceAppealSummary,
} from '@/types/appeal';

const router = useRouter();

const loading = ref(false);
const items = ref<GovernanceAppealSummary[]>([]);
const page = ref(1);
const pageSize = ref(10);
const total = ref(0);
const targetTypeFilter = ref<AppealTargetType | ''>('');
const statusFilter = ref<AppealStatus | ''>('PENDING');

const reviewDialogVisible = ref(false);
const reviewSubmitting = ref(false);
const reviewDecision = ref<AppealReviewDecision>('APPROVE');
const reviewTarget = ref<GovernanceAppealSummary | null>(null);
const reviewFormRef = ref<FormInstance>();
const reviewForm = reactive({
  reason: '',
});

const reviewRules: FormRules<typeof reviewForm> = {
  reason: [
    { required: true, message: '请输入审核结论说明', trigger: ['blur', 'change'] },
    { max: 512, message: '审核结论不能超过 512 个字符', trigger: ['blur', 'change'] },
  ],
};

const reviewDialogTitle = computed(() =>
  reviewDecision.value === 'APPROVE' ? '通过治理申诉' : '驳回治理申诉',
);

const reviewActionHint = computed(() => {
  if (!reviewTarget.value) {
    return '';
  }
  if (reviewDecision.value === 'APPROVE') {
    return reviewTarget.value.targetType === 'MERCHANT'
      ? '通过后将同事务自动恢复该商家主体为「正常营业」状态，商家即可恢复正常经营或继续处理旗下场馆申诉。'
      : '通过后将同事务自动恢复该场馆为「未上架」状态，商家确认无误后可自行重新上架营业。';
  }
  return '驳回申诉不会解除当前的停用或强制下架状态，且会保留原治理原因；商家整改后可重新发起申诉。';
});

function formatDateTime(value?: string | null): string {
  if (!value) {
    return '-';
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

async function fetchAppeals(): Promise<void> {
  loading.value = true;
  try {
    const result = await appealApi.listAdminAppeals({
      page: page.value,
      pageSize: pageSize.value,
      targetType: targetTypeFilter.value,
      status: statusFilter.value,
    });
    items.value = result.items;
    total.value = result.total;
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载平台申诉列表失败');
  } finally {
    loading.value = false;
  }
}

function handleFilterChange(): void {
  page.value = 1;
  void fetchAppeals();
}

function openReviewDialog(row: GovernanceAppealSummary, decision: AppealReviewDecision): void {
  reviewTarget.value = row;
  reviewDecision.value = decision;
  reviewForm.reason = '';
  reviewDialogVisible.value = true;
}

async function submitReview(): Promise<void> {
  if (!reviewFormRef.value || !reviewTarget.value) {
    return;
  }
  const valid = await reviewFormRef.value.validate().catch(() => false);
  if (!valid) {
    return;
  }

  reviewSubmitting.value = true;
  try {
    await appealApi.reviewAppeal(reviewTarget.value.appealId, {
      decision: reviewDecision.value,
      reason: reviewForm.reason.trim(),
    });
    ElMessage.success(
      reviewDecision.value === 'APPROVE'
        ? '申诉已通过，已同步恢复目标状态'
        : '已驳回该申诉，原治理状态保持不变',
    );
    reviewDialogVisible.value = false;
    await fetchAppeals();
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '审核申诉失败');
  } finally {
    reviewSubmitting.value = false;
  }
}

onMounted(() => {
  void fetchAppeals();
});
</script>

<template>
  <div class="admin-appeal-page">
    <section class="svp-surface-card toolbar-card">
      <div>
        <h1 class="page-heading">治理申诉审核</h1>
        <p class="page-subheading">
          集中审核商家主体停用恢复申诉与场馆强下架整改申诉，通过后将自动恢复目标状态
        </p>
      </div>

      <div class="toolbar-actions">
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
          style="width: 152px"
          @change="handleFilterChange"
        >
          <el-option label="待审核" value="PENDING" />
          <el-option label="已通过" value="APPROVED" />
          <el-option label="已驳回" value="REJECTED" />
          <el-option label="已自动关闭" value="CLOSED" />
        </el-select>

        <el-button :loading="loading" :icon="Refresh" @click="fetchAppeals">刷新</el-button>
      </div>
    </section>

    <section class="svp-surface-card table-card">
      <el-table v-loading="loading" :data="items" stripe style="width: 100%">
        <el-table-column label="申诉对象" min-width="210">
          <template #default="{ row }">
            <div class="target-cell">
              <el-tag size="small" effect="plain">
                {{ getAppealTargetTypeLabel(row.targetType) }}
              </el-tag>
              <strong class="target-name">{{ row.targetName || '-' }}</strong>
              <div v-if="row.targetType === 'VENUE'" class="sub-meta">
                所属商家：{{ row.merchantName || '-' }}
              </div>
              <el-button
                v-if="row.venueId"
                link
                type="primary"
                size="small"
                @click="router.push(`/admin/venues/${row.venueId}`)"
              >
                查看场馆详情
              </el-button>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="治理原因与整改说明" min-width="300">
          <template #default="{ row }">
            <div class="content-cell">
              <div v-if="row.reasonSnapshot" class="reason-snapshot">
                原治理原因：{{ row.reasonSnapshot }}
              </div>
              <div class="appeal-text">{{ row.appealContent }}</div>
              <div v-if="row.contactName || row.contactPhone" class="sub-meta">
                补充联系：{{ row.contactName || '-' }} · {{ row.contactPhone || '-' }}
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="申诉状态" width="120">
          <template #default="{ row }">
            <el-tag :type="getAppealStatusTagType(row.appealStatus)" size="small" effect="light">
              {{ getAppealStatusLabel(row.appealStatus) }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="审核结论" min-width="200">
          <template #default="{ row }">
            <div v-if="row.reviewReason" class="review-cell">
              <div>{{ row.reviewReason }}</div>
              <div class="sub-meta">{{ formatDateTime(row.reviewedAt) }}</div>
            </div>
            <span v-else class="sub-meta">待处理</span>
          </template>
        </el-table-column>

        <el-table-column label="提交时间" width="165">
          <template #default="{ row }">
            <span class="sub-meta">{{ formatDateTime(row.createdAt) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="160" align="right">
          <template #default="{ row }">
            <div v-if="row.appealStatus === 'PENDING'" class="row-actions">
              <el-button
                link
                type="primary"
                @click="openReviewDialog(row as GovernanceAppealSummary, 'APPROVE')"
              >
                通过
              </el-button>
              <el-button
                link
                type="danger"
                @click="openReviewDialog(row as GovernanceAppealSummary, 'REJECT')"
              >
                驳回
              </el-button>
            </div>
            <span v-else class="sub-meta">已归档</span>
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

    <el-dialog
      v-model="reviewDialogVisible"
      :title="reviewDialogTitle"
      width="520px"
      :close-on-click-modal="false"
      :close-on-press-escape="!reviewSubmitting"
      :show-close="!reviewSubmitting"
      destroy-on-close
    >
      <div v-if="reviewTarget" class="review-context">
        <div class="context-line">
          <span class="context-label">申诉对象</span>
          <strong>{{ getAppealTargetTypeLabel(reviewTarget.targetType) }} · {{ reviewTarget.targetName }}</strong>
        </div>
        <div v-if="reviewTarget.reasonSnapshot" class="context-line">
          <span class="context-label">原治理原因</span>
          <span class="reason-snapshot">{{ reviewTarget.reasonSnapshot }}</span>
        </div>
        <div class="context-line">
          <span class="context-label">整改说明</span>
          <span>{{ reviewTarget.appealContent }}</span>
        </div>
      </div>

      <el-alert
        :title="reviewActionHint"
        :type="reviewDecision === 'APPROVE' ? 'info' : 'warning'"
        show-icon
        :closable="false"
        class="dialog-alert"
      />

      <el-form
        ref="reviewFormRef"
        :model="reviewForm"
        :rules="reviewRules"
        label-position="top"
        require-asterisk-position="right"
      >
        <el-form-item label="审核结论说明" prop="reason">
          <el-input
            v-model="reviewForm.reason"
            type="textarea"
            :rows="3"
            maxlength="512"
            show-word-limit
            placeholder="请输入审核通过或驳回的具体说明"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="reviewSubmitting" @click="reviewDialogVisible = false">取消</el-button>
          <el-button
            :type="reviewDecision === 'APPROVE' ? 'success' : 'danger'"
            :loading="reviewSubmitting"
            @click="submitReview"
          >
            {{ reviewDecision === 'APPROVE' ? '确认通过并恢复' : '确认驳回' }}
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.admin-appeal-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.toolbar-card,
.table-card {
  padding: 20px 24px;
}

.toolbar-card {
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
  flex-wrap: wrap;
}

.target-cell,
.content-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
}

.target-name {
  font-size: 13px;
  color: var(--svp-text-primary);
}

.reason-snapshot {
  font-size: 12px;
  color: var(--svp-danger-text);
}

.appeal-text,
.review-cell {
  font-size: 13px;
  color: var(--svp-text-primary);
  line-height: 1.5;
}

.sub-meta {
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

.review-context {
  margin-bottom: 16px;
  padding: 12px 16px;
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-subtle);
  border: 1px solid var(--svp-border);
  display: flex;
  flex-direction: column;
  gap: 8px;
  font-size: 13px;
}

.context-line {
  display: flex;
  gap: 12px;
  align-items: flex-start;
}

.context-label {
  flex-shrink: 0;
  min-width: 72px;
  color: var(--svp-text-secondary);
  font-weight: 600;
}

.dialog-alert {
  margin-bottom: 16px;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}
</style>

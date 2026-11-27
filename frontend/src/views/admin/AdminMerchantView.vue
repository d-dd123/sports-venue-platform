<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { Refresh } from '@element-plus/icons-vue';
import { merchantApi } from '@/api/merchant';
import { isApiRequestError } from '@/types/api';
import type { MerchantApplication, MerchantStatus } from '@/types/merchant';

type ActionMode = 'APPROVE' | 'REJECT' | 'DISABLE' | 'ENABLE';

const loading = ref(false);
const items = ref<MerchantApplication[]>([]);
const page = ref(1);
const pageSize = ref(10);
const total = ref(0);
const statusFilter = ref<MerchantStatus | ''>('');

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

const actionTitleMap: Record<ActionMode, string> = {
  APPROVE: '通过商家入驻申请',
  REJECT: '驳回商家入驻申请',
  DISABLE: '停用商家主体',
  ENABLE: '恢复启用商家主体',
};

function formatDateTime(value?: string | null): string {
  if (!value) {
    return '-';
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

async function fetchList(): Promise<void> {
  loading.value = true;
  try {
    const result = await merchantApi.listApplications({
      page: page.value,
      pageSize: pageSize.value,
      status: statusFilter.value,
    });
    items.value = result.items;
    total.value = result.total;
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

onMounted(() => {
  void fetchList();
});
</script>

<template>
  <div class="admin-merchant-page">
    <section class="svp-card toolbar-card">
      <div>
        <h1 class="page-heading">商家入驻与主体管理</h1>
        <p class="page-subheading">审核用户提交的商家入驻申请，并对已通过商家执行启停管理</p>
      </div>

      <div class="toolbar-actions">
        <el-select
          v-model="statusFilter"
          placeholder="筛选状态"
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

    <section class="svp-card table-card">
      <el-table v-loading="loading" :data="items" stripe style="width: 100%">
        <el-table-column prop="merchantId" label="商家 ID" width="190">
          <template #default="{ row }">
            <span class="mono-text">{{ row.merchantId }}</span>
          </template>
        </el-table-column>

        <el-table-column prop="businessName" label="经营主体名称" min-width="180" />
        <el-table-column prop="contactName" label="联系人" width="110" />

        <el-table-column prop="contactPhone" label="联系手机" width="130">
          <template #default="{ row }">
            <span class="mono-text">{{ row.contactPhone }}</span>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag
              size="small"
              :type="statusMeta[row.merchantStatus as MerchantStatus]?.type ?? 'info'"
              effect="light"
            >
              {{ statusMeta[row.merchantStatus as MerchantStatus]?.label ?? row.merchantStatus }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="审核/状态说明" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span>{{ row.reviewReason || '-' }}</span>
          </template>
        </el-table-column>

        <el-table-column label="更新时间" width="175">
          <template #default="{ row }">
            <span class="time-text">{{ formatDateTime(row.updatedAt) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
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
              <span v-else class="no-action">-</span>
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

.row-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.no-action,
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

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { Refresh, Search, View } from '@element-plus/icons-vue';
import { orderApi } from '@/api/order';
import OrderReadonlyDetailDrawer from '@/components/order/OrderReadonlyDetailDrawer.vue';
import { isApiRequestError } from '@/types/api';
import { formatUtcDateTimeInZone } from '@/types/booking';
import { formatCourtDisplayName } from '@/types/court';
import {
  ORDER_CLOSE_REASON_LABEL,
  ORDER_STATUS_META,
  type OrderDetail,
  type OrderStatus,
  type OrderSummary,
} from '@/types/order';
import { SPORT_TYPE_LABEL_MAP } from '@/types/venue';
import { formatConsumerPrice } from '@/utils/venueBookingView';

const loading = ref(false);
const items = ref<OrderSummary[]>([]);
const page = ref(1);
const pageSize = ref(20);
const total = ref(0);

const filters = reactive<{
  orderNo: string;
  status: OrderStatus | '';
  userId: string;
  merchantId: string;
  venueId: string;
  businessDate: string;
}>({
  orderNo: '',
  status: '',
  userId: '',
  merchantId: '',
  venueId: '',
  businessDate: '',
});

const drawerVisible = ref(false);
const loadingDetail = ref(false);
const currentDetail = ref<OrderDetail | null>(null);

const orderStatusOptions: Array<{ value: OrderStatus; label: string }> = [
  { value: 'PENDING_PAYMENT', label: '待支付' },
  { value: 'PAID', label: '已支付' },
  { value: 'CLOSED', label: '已关闭' },
];

async function fetchOrders(): Promise<void> {
  loading.value = true;
  try {
    const result = await orderApi.listAdminOrders({
      page: page.value,
      pageSize: pageSize.value,
      orderNo: filters.orderNo,
      status: filters.status,
      userId: filters.userId,
      merchantId: filters.merchantId,
      venueId: filters.venueId,
      businessDate: filters.businessDate,
    });
    items.value = result.items;
    total.value = result.total;
    page.value = result.page;
    pageSize.value = result.pageSize;
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载平台订单列表失败');
  } finally {
    loading.value = false;
  }
}

function handleSearch(): void {
  page.value = 1;
  void fetchOrders();
}

function handleReset(): void {
  filters.orderNo = '';
  filters.status = '';
  filters.userId = '';
  filters.merchantId = '';
  filters.venueId = '';
  filters.businessDate = '';
  page.value = 1;
  void fetchOrders();
}

function handlePageChange(nextPage: number): void {
  page.value = nextPage;
  void fetchOrders();
}

function handlePageSizeChange(nextSize: number): void {
  pageSize.value = nextSize;
  page.value = 1;
  void fetchOrders();
}

async function openDetail(orderId: string): Promise<void> {
  drawerVisible.value = true;
  loadingDetail.value = true;
  currentDetail.value = null;
  try {
    currentDetail.value = await orderApi.getAdminOrderDetail(orderId);
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载订单详情失败');
  } finally {
    loadingDetail.value = false;
  }
}

onMounted(() => {
  void fetchOrders();
});
</script>

<template>
  <div class="admin-orders-page">
    <section class="svp-surface-card header-card">
      <div class="header-row">
        <div>
          <h1 class="page-heading">平台订单</h1>
          <p class="page-subheading">
            只读检索全平台订单、费用明细与支付记录
          </p>
        </div>
        <el-button :icon="Refresh" :loading="loading" @click="fetchOrders">
          刷新列表
        </el-button>
      </div>

      <div class="filter-bar">
        <el-input
          v-model="filters.orderNo"
          clearable
          placeholder="订单编号（支持模糊）"
          style="width: 210px"
          @keyup.enter="handleSearch"
        />

        <el-select
          v-model="filters.status"
          clearable
          placeholder="全部状态"
          style="width: 135px"
        >
          <el-option
            v-for="opt in orderStatusOptions"
            :key="opt.value"
            :label="opt.label"
            :value="opt.value"
          />
        </el-select>

        <el-input
          v-model="filters.userId"
          clearable
          placeholder="用户 ID"
          style="width: 165px"
          @keyup.enter="handleSearch"
        />

        <el-input
          v-model="filters.merchantId"
          clearable
          placeholder="商家 ID"
          style="width: 165px"
          @keyup.enter="handleSearch"
        />

        <el-input
          v-model="filters.venueId"
          clearable
          placeholder="场馆 ID"
          style="width: 165px"
          @keyup.enter="handleSearch"
        />

        <el-date-picker
          v-model="filters.businessDate"
          type="date"
          value-format="YYYY-MM-DD"
          clearable
          placeholder="预约日期"
          style="width: 155px"
        />

        <el-button type="primary" :icon="Search" @click="handleSearch">
          查询
        </el-button>
        <el-button @click="handleReset">重置</el-button>
      </div>
    </section>

    <section class="svp-surface-card table-card">
      <el-table v-loading="loading" :data="items" stripe style="width: 100%">
        <el-table-column label="订单编号" min-width="195">
          <template #default="{ row }">
            <div class="mono-text order-no-text">{{ (row as OrderSummary).orderNo }}</div>
            <div class="sub-muted mono-text">ID {{ (row as OrderSummary).orderId }}</div>
          </template>
        </el-table-column>

        <el-table-column label="归属主体（用户 / 商家）" min-width="210">
          <template #default="{ row }">
            <div class="sub-muted">
              用户：{{ (row as OrderSummary).userNickname || '未设置昵称' }}
              <span class="mono-text">（{{ (row as OrderSummary).userId }}）</span>
            </div>
            <div class="mono-text sub-muted">商家：{{ (row as OrderSummary).merchantIdSnapshot }}</div>
          </template>
        </el-table-column>

        <el-table-column label="场馆与场地" min-width="210">
          <template #default="{ row }">
            <div class="venue-name-text">{{ (row as OrderSummary).venueNameSnapshot }}</div>
            <div class="court-meta">
              <el-tag size="small" effect="plain">
                {{
                  SPORT_TYPE_LABEL_MAP[(row as OrderSummary).sportTypeSnapshot] ??
                  (row as OrderSummary).sportTypeSnapshot
                }}
              </el-tag>
              <span>
                {{
                  formatCourtDisplayName(
                    (row as OrderSummary).sportTypeSnapshot,
                    (row as OrderSummary).courtCodeSnapshot,
                  )
                }}
              </span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="预约日期 / 时长" width="145">
          <template #default="{ row }">
            <div class="mono-text">{{ (row as OrderSummary).businessDate }}</div>
            <div class="sub-muted">共 {{ (row as OrderSummary).slotCount }} 小时</div>
          </template>
        </el-table-column>

        <el-table-column label="订单总额" width="115" align="right">
          <template #default="{ row }">
            <span class="amount-text mono-text">
              {{ formatConsumerPrice((row as OrderSummary).totalAmount) }}
            </span>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="160">
          <template #default="{ row }">
            <el-tag
              size="small"
              :type="
                (row as OrderSummary).refundStatus === 'REFUNDED'
                  ? 'info'
                  : (ORDER_STATUS_META[(row as OrderSummary).orderStatus]?.type ?? 'info')
              "
            >
              {{
                (row as OrderSummary).refundStatus === 'REFUNDED'
                  ? '已全额退款'
                  : (ORDER_STATUS_META[(row as OrderSummary).orderStatus]?.label ??
                    (row as OrderSummary).orderStatus)
              }}
            </el-tag>
            <div v-if="(row as OrderSummary).closeReason" class="sub-muted">
              {{
                ORDER_CLOSE_REASON_LABEL[(row as OrderSummary).closeReason!] ??
                (row as OrderSummary).closeReason
              }}
            </div>
          </template>
        </el-table-column>

        <el-table-column label="创建时间" min-width="175">
          <template #default="{ row }">
            <span class="mono-text sub-muted">
              {{
                formatUtcDateTimeInZone(
                  (row as OrderSummary).createdAt,
                  (row as OrderSummary).venueZoneId,
                )
              }}
            </span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              :icon="View"
              @click="openDetail((row as OrderSummary).orderId)"
            >
              查看详情
            </el-button>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty description="暂无符合条件的平台订单" />
        </template>
      </el-table>

      <div v-if="total > 0" class="pagination-bar">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @current-change="handlePageChange"
          @size-change="handlePageSizeChange"
        />
      </div>
    </section>

    <OrderReadonlyDetailDrawer
      v-model:visible="drawerVisible"
      :loading="loadingDetail"
      :detail="currentDetail"
      title="平台订单详情（只读）"
      :show-user-id="true"
    />
  </div>
</template>

<style scoped>
.admin-orders-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.header-card,
.table-card {
  padding: 20px 22px;
}

.header-row {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 14px;
}

.filter-bar {
  margin-top: 16px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.page-heading {
  margin: 0;
  font-size: 22px;
  font-weight: 700;
  color: var(--svp-ink);
  letter-spacing: -0.02em;
}

.page-subheading {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--svp-text-muted);
}

.order-no-text {
  font-weight: 600;
  color: var(--svp-text-primary);
}

.venue-name-text {
  font-weight: 600;
  color: var(--svp-text-primary);
  margin-bottom: 4px;
}

.court-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  color: var(--svp-text-secondary);
}

.amount-text {
  font-weight: 600;
  color: var(--svp-text-primary);
}

.sub-muted {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.pagination-bar {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}

.mono-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}
</style>

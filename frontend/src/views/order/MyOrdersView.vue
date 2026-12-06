<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { Calendar, Refresh, Tickets } from '@element-plus/icons-vue';
import { orderApi } from '@/api/order';
import { isApiRequestError } from '@/types/api';
import { formatUtcDateTimeInZone } from '@/types/booking';
import { formatCourtDisplayName } from '@/types/court';
import {
  getOrderBusinessStatusMeta,
  type OrderStatus,
  type OrderSummary,
} from '@/types/order';
import { SPORT_TYPE_LABEL_MAP } from '@/types/venue';
import { getSportCoverImage } from '@/utils/sportMedia';
import { formatConsumerPrice } from '@/utils/venueBookingView';

const router = useRouter();

const loading = ref(false);
const items = ref<OrderSummary[]>([]);
const page = ref(1);
const pageSize = ref(12);
const total = ref(0);
const statusFilter = ref<OrderStatus | ''>('');

const orderStatusOptions: Array<{ value: OrderStatus | ''; label: string }> = [
  { value: '', label: '全部订单' },
  { value: 'PENDING_PAYMENT', label: '待支付' },
  { value: 'PAID', label: '支付成功' },
  { value: 'CLOSED', label: '已关闭 / 已取消' },
];

async function fetchOrders(): Promise<void> {
  loading.value = true;
  try {
    const result = await orderApi.listMyOrders({
      page: page.value,
      pageSize: pageSize.value,
      status: statusFilter.value,
    });
    items.value = result.items;
    total.value = result.total;
    page.value = result.page;
    pageSize.value = result.pageSize;
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载订单列表失败');
  } finally {
    loading.value = false;
  }
}

function selectStatus(status: OrderStatus | ''): void {
  if (statusFilter.value === status) {
    return;
  }
  statusFilter.value = status;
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

function goToOrderDetail(orderId: string): void {
  void router.push({ name: 'order-detail', params: { orderId } });
}

function goToVenue(venueId: string): void {
  void router.push({ name: 'venue-detail', params: { venueId } });
}

function goToVenues(): void {
  void router.push({ name: 'venues' });
}

onMounted(() => {
  void fetchOrders();
});
</script>

<template>
  <div class="my-orders-page">
    <section class="svp-surface-card header-card">
      <div class="header-row">
        <div>
          <h1 class="page-heading">我的订单</h1>
          <p class="page-subheading">
            查看个人场馆订单、支付进度与场地费用明细
          </p>
        </div>

        <div class="header-actions">
          <el-button :icon="Refresh" :loading="loading" @click="fetchOrders">刷新</el-button>
          <el-button type="primary" :icon="Calendar" @click="goToVenues">去预约场馆</el-button>
        </div>
      </div>

      <div class="filter-pills">
        <button
          v-for="opt in orderStatusOptions"
          :key="opt.label"
          type="button"
          class="status-pill"
          :class="{ 'is-active': statusFilter === opt.value }"
          @click="selectStatus(opt.value)"
        >
          {{ opt.label }}
        </button>
      </div>
    </section>

    <div v-loading="loading" class="cards-wrap">
      <el-empty
        v-if="!loading && items.length === 0"
        description="暂无符合条件的订单记录"
        class="svp-surface-card empty-card"
      >
        <el-button type="primary" @click="goToVenues">浏览场馆并预约</el-button>
      </el-empty>

      <div v-else class="order-cards-list">
        <article
          v-for="row in items"
          :key="row.orderId"
          class="svp-surface-card order-item-card"
        >
          <img
            :src="getSportCoverImage(row.sportTypeSnapshot)"
            :alt="row.venueNameSnapshot"
            class="item-thumb"
            @click="goToVenue(row.venueId)"
          />

          <div class="item-body">
            <div class="item-top-row">
              <div class="item-badges">
                <span class="sport-tag">
                  {{ SPORT_TYPE_LABEL_MAP[row.sportTypeSnapshot] ?? row.sportTypeSnapshot }}
                </span>
                <el-tag
                  size="small"
                  :type="getOrderBusinessStatusMeta(row.orderStatus, row.closeReason, row.refundStatus).type"
                >
                  {{ getOrderBusinessStatusMeta(row.orderStatus, row.closeReason, row.refundStatus).label }}
                </el-tag>
              </div>
              <span class="item-price mono-text">
                {{ formatConsumerPrice(row.totalAmount) }}
              </span>
            </div>

            <h2 class="item-venue-name" @click="goToVenue(row.venueId)">
              {{ row.venueNameSnapshot }}
            </h2>

            <div class="item-meta-line">
              <span>{{ formatCourtDisplayName(row.sportTypeSnapshot, row.courtCodeSnapshot) }}</span>
              <span class="sep">·</span>
              <span class="mono-text">{{ row.businessDate }}</span>
              <span class="sep">·</span>
              <span>共 {{ row.slotCount }} 小时</span>
            </div>

            <div class="item-foot-row">
              <div class="foot-meta">
                <span class="mono-text">订单号 {{ row.orderNo }}</span>
                <span class="sep">·</span>
                <span class="mono-text">
                  <template v-if="row.orderStatus === 'PENDING_PAYMENT'">
                    支付截止 {{ formatUtcDateTimeInZone(row.paymentDeadline, row.venueZoneId) }}
                  </template>
                  <template v-else>
                    下单 {{ formatUtcDateTimeInZone(row.createdAt, row.venueZoneId) }}
                  </template>
                </span>
              </div>

              <el-button
                size="small"
                :type="row.orderStatus === 'PENDING_PAYMENT' ? 'primary' : 'default'"
                :icon="Tickets"
                @click="goToOrderDetail(row.orderId)"
              >
                {{ row.orderStatus === 'PENDING_PAYMENT' ? '立即支付' : '查看订单' }}
              </el-button>
            </div>
          </div>
        </article>
      </div>
    </div>

    <div v-if="total > 0" class="pagination-bar">
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="pageSize"
        :total="total"
        :page-sizes="[12, 24, 48]"
        layout="total, sizes, prev, pager, next"
        @current-change="handlePageChange"
        @size-change="handlePageSizeChange"
      />
    </div>
  </div>
</template>

<style scoped>
.my-orders-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.header-card {
  padding: 20px 24px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.header-row {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
}

.page-heading {
  margin: 0;
  font-size: 20px;
  font-weight: 700;
  color: var(--svp-ink);
}

.page-subheading {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--svp-text-muted);
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.filter-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.status-pill {
  border: 1px solid var(--svp-border);
  background: var(--svp-bg-page);
  color: var(--svp-text-secondary);
  border-radius: var(--svp-radius-md);
  height: 32px;
  padding: 0 12px;
  font-size: 13px;
  font-weight: 500;
  font-family: inherit;
  cursor: pointer;
  transition:
    background-color var(--svp-duration-fast) var(--svp-ease),
    border-color var(--svp-duration-fast) var(--svp-ease),
    color var(--svp-duration-fast) var(--svp-ease);
}

.status-pill:hover {
  border-color: var(--svp-border-strong);
  color: var(--svp-ink);
}

.status-pill.is-active {
  background: var(--svp-ink);
  border-color: var(--svp-ink);
  color: var(--svp-text-inverse);
  font-weight: 600;
}

.cards-wrap {
  min-height: 220px;
}

.empty-card {
  padding: 40px 24px;
}

.order-cards-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.order-item-card {
  padding: 16px 20px;
  display: flex;
  align-items: center;
  gap: 16px;
}

.item-thumb {
  width: 124px;
  height: 88px;
  border-radius: var(--svp-radius-md);
  object-fit: cover;
  flex-shrink: 0;
  cursor: pointer;
}

.item-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.item-top-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.item-badges {
  display: flex;
  align-items: center;
  gap: 8px;
}

.sport-tag {
  font-size: 12px;
  font-weight: 500;
  padding: 2px 8px;
  border-radius: var(--svp-radius-xs);
  background: var(--svp-bg-subtle);
  color: var(--svp-text-secondary);
}

.item-price {
  font-size: 20px;
  font-weight: 700;
  color: var(--svp-ink);
}

.item-venue-name {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--svp-ink);
  cursor: pointer;
}

.item-venue-name:hover {
  color: var(--svp-primary);
}

.item-meta-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 13px;
  color: var(--svp-text-secondary);
}

.sep {
  color: var(--svp-border-strong);
}

.item-foot-row {
  margin-top: 4px;
  padding-top: 12px;
  border-top: 1px solid var(--svp-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
}

.foot-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 12px;
  color: var(--svp-text-muted);
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
}

@media (max-width: 640px) {
  .order-item-card {
    flex-direction: column;
    align-items: stretch;
  }

  .item-thumb {
    width: 100%;
    height: 152px;
  }
}
</style>

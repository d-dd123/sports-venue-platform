<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { ArrowRight, Calendar, Refresh, Tickets } from '@element-plus/icons-vue';
import { bookingApi } from '@/api/booking';
import { isApiRequestError } from '@/types/api';
import {
  BOOKING_STATUS_META,
  formatUtcDateTimeInZone,
  formatUtcSlotInVenueZone,
  type BookingDetail,
  type BookingStatus,
  type BookingSummary,
} from '@/types/booking';
import { formatCourtDisplayName } from '@/types/court';
import { SPORT_TYPE_LABEL_MAP } from '@/types/venue';
import { getSportCoverImage } from '@/utils/sportMedia';
import { formatConsumerPrice } from '@/utils/venueBookingView';

const router = useRouter();

const loading = ref(false);
const items = ref<BookingSummary[]>([]);
const page = ref(1);
const pageSize = ref(12);
const total = ref(0);
const statusFilter = ref<BookingStatus | ''>('');

const drawerVisible = ref(false);
const loadingDetail = ref(false);
const currentDetail = ref<BookingDetail | null>(null);

const bookingStatusOptions: Array<{ value: BookingStatus | ''; label: string }> = [
  { value: '', label: '全部预约' },
  { value: 'PENDING_PAYMENT', label: '待支付' },
  { value: 'CONFIRMED', label: '预约已确认' },
  { value: 'CANCELLED', label: '已取消' },
  { value: 'EXPIRED', label: '预约已过期' },
];

async function fetchBookings(): Promise<void> {
  loading.value = true;
  try {
    const result = await bookingApi.listMyBookings({
      page: page.value,
      pageSize: pageSize.value,
      status: statusFilter.value,
    });
    items.value = result.items;
    total.value = result.total;
    page.value = result.page;
    pageSize.value = result.pageSize;
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载预约记录失败');
  } finally {
    loading.value = false;
  }
}

function selectStatus(status: BookingStatus | ''): void {
  if (statusFilter.value === status) {
    return;
  }
  statusFilter.value = status;
  page.value = 1;
  void fetchBookings();
}

function handlePageChange(nextPage: number): void {
  page.value = nextPage;
  void fetchBookings();
}

function handlePageSizeChange(nextSize: number): void {
  pageSize.value = nextSize;
  page.value = 1;
  void fetchBookings();
}

async function openBookingDetail(bookingId: string): Promise<void> {
  drawerVisible.value = true;
  await loadBookingDetail(bookingId);
}

async function loadBookingDetail(bookingId: string): Promise<void> {
  loadingDetail.value = true;
  try {
    currentDetail.value = await bookingApi.getBookingDetail(bookingId);
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载预约详情失败');
  } finally {
    loadingDetail.value = false;
  }
}

function goToOrder(orderId: string): void {
  drawerVisible.value = false;
  void router.push({ name: 'order-detail', params: { orderId } });
}

function goToVenue(venueId: string): void {
  drawerVisible.value = false;
  void router.push({ name: 'venue-detail', params: { venueId } });
}

function goToVenues(): void {
  void router.push({ name: 'venues' });
}

onMounted(() => {
  void fetchBookings();
});
</script>

<template>
  <div class="my-bookings-page">
    <section class="svp-surface-card header-card">
      <div class="header-row">
        <div>
          <h1 class="page-heading">我的预约</h1>
          <p class="page-subheading">
            查看您预订的场馆场次、时间安排与对应订单状态
          </p>
        </div>

        <div class="header-actions">
          <el-button :icon="Refresh" :loading="loading" @click="fetchBookings">刷新</el-button>
          <el-button type="primary" :icon="Calendar" @click="goToVenues">去预约场馆</el-button>
        </div>
      </div>

      <div class="filter-pills">
        <button
          v-for="opt in bookingStatusOptions"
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
        description="暂无符合条件的预约记录"
        class="svp-surface-card empty-card"
      >
        <el-button type="primary" @click="goToVenues">浏览场馆并预约</el-button>
      </el-empty>

      <div v-else class="booking-cards-list">
        <article
          v-for="row in items"
          :key="row.bookingId"
          class="svp-surface-card booking-item-card"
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
                  :type="BOOKING_STATUS_META[row.bookingStatus]?.type ?? 'info'"
                >
                  {{ BOOKING_STATUS_META[row.bookingStatus]?.label ?? row.bookingStatus }}
                </el-tag>
              </div>
              <span class="item-price mono-text">
                {{ formatConsumerPrice(row.quotedTotalAmount) }}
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
              <span class="foot-time mono-text">
                <template v-if="row.bookingStatus === 'PENDING_PAYMENT'">
                  请在 {{ formatUtcDateTimeInZone(row.holdExpiresAt, row.venueZoneId) }} 前支付
                </template>
                <template v-else>
                  预订时间：{{ formatUtcDateTimeInZone(row.createdAt, row.venueZoneId) }}
                </template>
              </span>

              <div class="foot-actions">
                <el-button size="small" @click="openBookingDetail(row.bookingId)">
                  预约明细
                </el-button>
                <el-button
                  v-if="row.orderId"
                  size="small"
                  :type="row.bookingStatus === 'PENDING_PAYMENT' ? 'primary' : 'default'"
                  :icon="Tickets"
                  @click="goToOrder(row.orderId)"
                >
                  {{ row.bookingStatus === 'PENDING_PAYMENT' ? '立即支付' : '查看订单' }}
                </el-button>
              </div>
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

    <el-drawer v-model="drawerVisible" title="预约详情" size="500px">
      <div v-loading="loadingDetail" class="drawer-body">
        <template v-if="currentDetail">
          <div class="drawer-hero-card">
            <div class="drawer-status-row">
              <el-tag
                :type="BOOKING_STATUS_META[currentDetail.bookingStatus]?.type ?? 'info'"
                size="default"
              >
                {{
                  BOOKING_STATUS_META[currentDetail.bookingStatus]?.label ??
                  currentDetail.bookingStatus
                }}
              </el-tag>
              <span class="drawer-total mono-text">
                {{ formatConsumerPrice(currentDetail.quotedTotalAmount) }}
              </span>
            </div>
            <h3 class="drawer-venue-title" @click="goToVenue(currentDetail.venueId)">
              {{ currentDetail.venueNameSnapshot }}
              <el-icon><ArrowRight /></el-icon>
            </h3>
            <div class="drawer-court-sub">
              {{
                formatCourtDisplayName(
                  currentDetail.sportTypeSnapshot,
                  currentDetail.courtCodeSnapshot,
                )
              }}
              · {{ SPORT_TYPE_LABEL_MAP[currentDetail.sportTypeSnapshot] ?? currentDetail.sportTypeSnapshot }}
            </div>
          </div>

          <div class="drawer-info-list">
            <div class="info-kv">
              <span>预约日期</span>
              <strong class="mono-text">{{ currentDetail.businessDate }}</strong>
            </div>
            <div class="info-kv">
              <span>预约时长</span>
              <strong>共 {{ currentDetail.slotCount }} 小时</strong>
            </div>
            <div v-if="currentDetail.bookingStatus === 'PENDING_PAYMENT'" class="info-kv">
              <span>支付截止时间</span>
              <strong class="mono-text">
                {{ formatUtcDateTimeInZone(currentDetail.holdExpiresAt, currentDetail.venueZoneId) }}
              </strong>
            </div>
            <div class="info-kv">
              <span>下单时间</span>
              <strong class="mono-text">
                {{ formatUtcDateTimeInZone(currentDetail.createdAt, currentDetail.venueZoneId) }}
              </strong>
            </div>
          </div>

          <div class="slots-section">
            <h4 class="section-subtitle">预约时段及费用明细</h4>
            <div class="drawer-slot-list">
              <div
                v-for="slot in currentDetail.slots"
                :key="slot.bookingSlotId"
                class="drawer-slot-row"
              >
                <span class="mono-text">
                  {{
                    formatUtcSlotInVenueZone(
                      slot.slotStartAtUtc,
                      slot.slotEndAtUtc,
                      currentDetail.venueZoneId,
                    )
                  }}
                </span>
                <strong class="mono-text">{{ formatConsumerPrice(slot.unitAmount) }}</strong>
              </div>
            </div>
          </div>

          <div class="drawer-footer-actions">
            <el-button @click="goToVenue(currentDetail.venueId)">查看场馆</el-button>
            <el-button
              v-if="currentDetail.orderId"
              type="primary"
              :icon="Tickets"
              @click="goToOrder(currentDetail.orderId)"
            >
              {{ currentDetail.bookingStatus === 'PENDING_PAYMENT' ? '立即去支付' : '查看订单详情' }}
            </el-button>
          </div>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<style scoped>
.my-bookings-page {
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

.booking-cards-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.booking-item-card {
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

.foot-time {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.foot-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
}

/* ===== Drawer ===== */
.drawer-body {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.drawer-hero-card {
  padding: 16px 20px;
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-subtle);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.drawer-status-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.drawer-total {
  font-size: 20px;
  font-weight: 700;
  color: var(--svp-ink);
}

.drawer-venue-title {
  margin: 4px 0 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--svp-ink);
  display: inline-flex;
  align-items: center;
  gap: 4px;
  cursor: pointer;
}

.drawer-court-sub {
  font-size: 13px;
  color: var(--svp-text-secondary);
}

.drawer-info-list {
  display: flex;
  flex-direction: column;
}

.info-kv {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 0;
  border-bottom: 1px solid var(--svp-border);
  font-size: 13px;
}

.info-kv span {
  color: var(--svp-text-muted);
}

.info-kv strong {
  color: var(--svp-ink);
}

.section-subtitle {
  margin: 0 0 12px;
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-ink);
}

.drawer-slot-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.drawer-slot-row {
  padding: 12px 16px;
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-subtle);
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13px;
}

.drawer-footer-actions {
  margin-top: 8px;
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

@media (max-width: 640px) {
  .booking-item-card {
    flex-direction: column;
    align-items: stretch;
  }

  .item-thumb {
    width: 100%;
    height: 152px;
  }
}
</style>

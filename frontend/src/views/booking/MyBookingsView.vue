<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { Calendar, Refresh, Tickets, View } from '@element-plus/icons-vue';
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
import { formatConsumerPrice } from '@/utils/venueBookingView';

const router = useRouter();

const loading = ref(false);
const items = ref<BookingSummary[]>([]);
const page = ref(1);
const pageSize = ref(20);
const total = ref(0);
const statusFilter = ref<BookingStatus | ''>('');

const drawerVisible = ref(false);
const loadingDetail = ref(false);
const currentDetail = ref<BookingDetail | null>(null);

const bookingStatusOptions: Array<{ value: BookingStatus; label: string }> = [
  { value: 'PENDING_PAYMENT', label: '待支付' },
  { value: 'ORDER_PENDING', label: '订单确认中' },
  { value: 'CONFIRMING', label: '预约确认中' },
  { value: 'CONFIRMED', label: '预约已确认' },
  { value: 'CANCELLED', label: '已取消' },
  { value: 'EXPIRED', label: '已超时关闭' },
  { value: 'CREATE_FAILED', label: '创建失败' },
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
    ElMessage.error(isApiRequestError(error) ? error.message : '加载预约列表失败');
  } finally {
    loading.value = false;
  }
}

function handleStatusChange(): void {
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
    <section class="svp-card header-card">
      <div class="header-row">
        <div>
          <h1 class="page-heading">我的预约</h1>
          <p class="page-subheading">
            查看您名下的场馆预约记录、时间片占用明细与关联订单状态
          </p>
        </div>

        <div class="header-actions">
          <el-select
            v-model="statusFilter"
            clearable
            placeholder="全部状态"
            style="width: 160px"
            @change="handleStatusChange"
          >
            <el-option
              v-for="opt in bookingStatusOptions"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value"
            />
          </el-select>

          <el-button :icon="Refresh" :loading="loading" @click="fetchBookings">
            刷新
          </el-button>

          <el-button type="primary" :icon="Calendar" @click="goToVenues">
            去预约场馆
          </el-button>
        </div>
      </div>
    </section>

    <section class="svp-card table-card">
      <el-table v-loading="loading" :data="items" stripe style="width: 100%">
        <el-table-column label="场馆与场地" min-width="230">
          <template #default="{ row }">
            <div class="venue-cell">
              <el-button
                link
                type="primary"
                class="venue-link-btn"
                @click="goToVenue((row as BookingSummary).venueId)"
              >
                {{ (row as BookingSummary).venueNameSnapshot }}
              </el-button>
              <div class="court-meta">
                <el-tag size="small" effect="plain">
                  {{
                    SPORT_TYPE_LABEL_MAP[(row as BookingSummary).sportTypeSnapshot] ??
                    (row as BookingSummary).sportTypeSnapshot
                  }}
                </el-tag>
                <span>
                  {{
                    formatCourtDisplayName(
                      (row as BookingSummary).sportTypeSnapshot,
                      (row as BookingSummary).courtCodeSnapshot,
                    )
                  }}
                </span>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="营业日 / 时长" width="160">
          <template #default="{ row }">
            <div class="mono-text">{{ (row as BookingSummary).businessDate }}</div>
            <div class="sub-muted">共 {{ (row as BookingSummary).slotCount }} 小时</div>
          </template>
        </el-table-column>

        <el-table-column label="报价总额" width="120" align="right">
          <template #default="{ row }">
            <span class="amount-text mono-text">
              {{ formatConsumerPrice((row as BookingSummary).quotedTotalAmount) }}
            </span>
          </template>
        </el-table-column>

        <el-table-column label="预约状态" width="130">
          <template #default="{ row }">
            <el-tag
              size="small"
              :type="BOOKING_STATUS_META[(row as BookingSummary).bookingStatus]?.type ?? 'info'"
            >
              {{
                BOOKING_STATUS_META[(row as BookingSummary).bookingStatus]?.label ??
                (row as BookingSummary).bookingStatus
              }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="支付/占用截止" min-width="175">
          <template #default="{ row }">
            <span class="mono-text sub-muted">
              {{
                formatUtcDateTimeInZone(
                  (row as BookingSummary).holdExpiresAt,
                  (row as BookingSummary).venueZoneId,
                )
              }}
            </span>
          </template>
        </el-table-column>

        <el-table-column label="创建时间" min-width="175">
          <template #default="{ row }">
            <span class="mono-text sub-muted">
              {{
                formatUtcDateTimeInZone(
                  (row as BookingSummary).createdAt,
                  (row as BookingSummary).venueZoneId,
                )
              }}
            </span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button
                link
                type="primary"
                :icon="View"
                @click="openBookingDetail((row as BookingSummary).bookingId)"
              >
                详情
              </el-button>
              <el-button
                v-if="(row as BookingSummary).orderId"
                link
                :type="(row as BookingSummary).bookingStatus === 'PENDING_PAYMENT' ? 'primary' : 'success'"
                :icon="Tickets"
                @click="goToOrder((row as BookingSummary).orderId!)"
              >
                {{ (row as BookingSummary).bookingStatus === 'PENDING_PAYMENT' ? '去支付' : '查看订单' }}
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty description="暂无符合条件的预约记录">
            <el-button type="primary" @click="goToVenues">浏览场馆并预约</el-button>
          </el-empty>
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

    <el-drawer v-model="drawerVisible" title="预约详情" size="520px">
      <div v-loading="loadingDetail" class="drawer-body">
        <template v-if="currentDetail">
          <div class="drawer-toolbar">
            <el-tag
              :type="BOOKING_STATUS_META[currentDetail.bookingStatus]?.type ?? 'info'"
              size="default"
            >
              {{
                BOOKING_STATUS_META[currentDetail.bookingStatus]?.label ??
                currentDetail.bookingStatus
              }}
            </el-tag>
            <div class="drawer-toolbar-actions">
              <el-button
                size="small"
                :icon="Refresh"
                :loading="loadingDetail"
                @click="loadBookingDetail(currentDetail.bookingId)"
              >
                刷新状态
              </el-button>
              <el-button
                v-if="currentDetail.orderId"
                size="small"
                type="primary"
                :icon="Tickets"
                @click="goToOrder(currentDetail.orderId)"
              >
                {{ currentDetail.bookingStatus === 'PENDING_PAYMENT' ? '去支付' : '前往订单详情' }}
              </el-button>
            </div>
          </div>

          <el-descriptions :column="1" border size="small">
            <el-descriptions-item label="预约单号">
              <span class="mono-text">{{ currentDetail.bookingId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="场馆名称">
              <el-button
                link
                type="primary"
                class="venue-link-btn"
                @click="goToVenue(currentDetail.venueId)"
              >
                {{ currentDetail.venueNameSnapshot }}
              </el-button>
            </el-descriptions-item>
            <el-descriptions-item label="场地 / 项目">
              {{
                formatCourtDisplayName(
                  currentDetail.sportTypeSnapshot,
                  currentDetail.courtCodeSnapshot,
                )
              }}
              （{{ SPORT_TYPE_LABEL_MAP[currentDetail.sportTypeSnapshot] ?? currentDetail.sportTypeSnapshot }}）
            </el-descriptions-item>
            <el-descriptions-item label="营业日（场馆当地）">
              <span class="mono-text">{{ currentDetail.businessDate }}</span>
              <span class="sub-muted">（{{ currentDetail.venueZoneId }}）</span>
            </el-descriptions-item>
            <el-descriptions-item label="报价合计">
              <span class="amount-text mono-text">
                {{ formatConsumerPrice(currentDetail.quotedTotalAmount) }}
              </span>
            </el-descriptions-item>
            <el-descriptions-item label="占用截止时间">
              <span class="mono-text">
                {{ formatUtcDateTimeInZone(currentDetail.holdExpiresAt, currentDetail.venueZoneId) }}
              </span>
            </el-descriptions-item>
            <el-descriptions-item label="关联订单 ID">
              <span class="mono-text">{{ currentDetail.orderId || '尚未关联订单' }}</span>
            </el-descriptions-item>
          </el-descriptions>

          <div class="slots-section">
            <h3 class="section-subtitle">预约时间片明细（共 {{ currentDetail.slots.length }} 片）</h3>
            <el-table :data="currentDetail.slots" border size="small">
              <el-table-column label="场馆当地时段" min-width="150">
                <template #default="{ row }">
                  <span class="mono-text">
                    {{
                      formatUtcSlotInVenueZone(
                        row.slotStartAtUtc,
                        row.slotEndAtUtc,
                        currentDetail.venueZoneId,
                      )
                    }}
                  </span>
                </template>
              </el-table-column>
              <el-table-column label="单价" width="110" align="right">
                <template #default="{ row }">
                  <span class="mono-text">{{ formatConsumerPrice(row.unitAmount) }}</span>
                </template>
              </el-table-column>
            </el-table>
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

.page-heading {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.page-subheading {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--svp-text-muted);
}

.header-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.venue-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
}

.venue-link-btn {
  padding: 0;
  height: auto;
  font-weight: 600;
  font-size: 14px;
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

.row-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.pagination-bar {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}

.drawer-body {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.drawer-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
}

.drawer-toolbar-actions {
  display: flex;
  gap: 8px;
}

.section-subtitle {
  margin: 0 0 10px;
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.mono-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}
</style>

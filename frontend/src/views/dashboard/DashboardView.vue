<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import {
  ArrowRight,
  Calendar,
  Location,
  Search,
  Setting,
  Shop,
  Tickets,
} from '@element-plus/icons-vue';
import { bookingApi } from '@/api/booking';
import { merchantApi } from '@/api/merchant';
import { venueApi } from '@/api/venue';
import MerchantApplicationDialog from '@/components/merchant/MerchantApplicationDialog.vue';
import { useAuthStore } from '@/stores/auth';
import { useMerchantStore } from '@/stores/merchant';
import { isApiRequestError } from '@/types/api';
import {
  BOOKING_STATUS_META,
  type BookingSummary,
} from '@/types/booking';
import { formatCourtDisplayName } from '@/types/court';
import type { MerchantApplication } from '@/types/merchant';
import {
  SPORT_TYPE_LABEL_MAP,
  SPORT_TYPE_OPTIONS,
  type SportType,
  type VenueSummary,
} from '@/types/venue';
import { HERO_ARENA_IMAGE, getVenueCoverImage } from '@/utils/sportMedia';
import { formatConsumerPrice } from '@/utils/venueBookingView';

const router = useRouter();
const authStore = useAuthStore();

const searchKeyword = ref('');
const loadingVenues = ref(false);
const featuredVenues = ref<VenueSummary[]>([]);
const upcomingBookings = ref<BookingSummary[]>([]);

const merchantDialogVisible = ref(false);
const myMerchantApplication = ref<MerchantApplication | null>(null);

const isMerchant = computed(() => authStore.hasRole(['MERCHANT']));
const isAdmin = computed(() => authStore.hasRole(['PLATFORM_ADMIN']));
const canShowMerchantEntry = computed(
  () => Boolean(authStore.user) && !isMerchant.value && !isAdmin.value,
);

const activeBookings = computed(() =>
  upcomingBookings.value
    .filter((item) =>
      ['PENDING_PAYMENT', 'ORDER_PENDING', 'CONFIRMING', 'CONFIRMED'].includes(item.bookingStatus),
    )
    .slice(0, 2),
);

function formatLocation(venue: VenueSummary): string {
  return [venue.city, venue.district].filter(Boolean).join(' · ') || venue.province;
}

function goSearchVenues(sportType?: SportType): void {
  const query: Record<string, string> = {};
  if (searchKeyword.value.trim()) {
    query.keyword = searchKeyword.value.trim();
  }
  if (sportType) {
    query.sportType = sportType;
  }
  void router.push({ name: 'venues', query });
}

function goToVenueDetail(venueId: string): void {
  void router.push({ name: 'venue-detail', params: { venueId } });
}

function goToBookingAction(booking: BookingSummary): void {
  if (booking.bookingStatus === 'PENDING_PAYMENT' && booking.orderId) {
    void router.push({ name: 'order-detail', params: { orderId: booking.orderId } });
    return;
  }
  void router.push({ name: 'bookings' });
}

async function loadHomeData(): Promise<void> {
  loadingVenues.value = true;
  try {
    const [venueRes, bookingRes] = await Promise.allSettled([
      venueApi.listPublicVenues({ page: 1, pageSize: 6 }),
      bookingApi.listMyBookings({ page: 1, pageSize: 5 }),
    ]);

    if (venueRes.status === 'fulfilled') {
      featuredVenues.value = venueRes.value.items;
    } else {
      ElMessage.error(
        isApiRequestError(venueRes.reason) ? venueRes.reason.message : '加载推荐场馆失败',
      );
    }

    if (bookingRes.status === 'fulfilled') {
      upcomingBookings.value = bookingRes.value.items;
    }
  } finally {
    loadingVenues.value = false;
  }
}

async function loadMyMerchantApplication(): Promise<void> {
  if (isMerchant.value) {
    await useMerchantStore().fetchMyMerchant();
    return;
  }
  if (!canShowMerchantEntry.value) {
    return;
  }
  try {
    myMerchantApplication.value = await merchantApi.getMyApplication();
  } catch (error) {
    if (isApiRequestError(error) && error.status === 404) {
      myMerchantApplication.value = null;
    }
  }
}

function handleMerchantApplicationSuccess(application: MerchantApplication): void {
  myMerchantApplication.value = application;
  ElMessage.success('入驻申请已提交，请等待平台审核');
}

onMounted(() => {
  void loadHomeData();
  void loadMyMerchantApplication();
});
</script>

<template>
  <div class="home-page">
    <!-- 1. 运动视觉 Hero 与快捷检索 -->
    <section class="hero-banner">
      <img :src="HERO_ARENA_IMAGE" alt="" class="hero-bg-img" aria-hidden="true" />
      <div class="hero-overlay" aria-hidden="true" />

      <div class="hero-content">
        <div class="hero-kicker">
          <span class="kicker-dot" />
          <span>欢迎回来，{{ authStore.user?.nickname || '运动伙伴' }}</span>
        </div>
        <h1 class="hero-title">选一座好场，即刻开练</h1>
        <p class="hero-subtitle">
          实时查看附近运动场馆空位与价格，按小时在线锁场，让每一次上场都更专注。
        </p>

        <div class="hero-search-row">
          <el-input
            v-model="searchKeyword"
            size="large"
            clearable
            placeholder="搜索你想去的场馆名称，例如：奥体、羽毛球馆..."
            :prefix-icon="Search"
            class="hero-search-input"
            @keyup.enter="goSearchVenues()"
          />
          <el-button
            type="primary"
            size="large"
            class="hero-search-btn"
            @click="goSearchVenues()"
          >
            寻找场馆
          </el-button>
        </div>

        <div class="hero-sport-pills">
          <button
            v-for="opt in SPORT_TYPE_OPTIONS"
            :key="opt.value"
            type="button"
            class="hero-sport-pill"
            @click="goSearchVenues(opt.value)"
          >
            {{ opt.label }}
          </button>
        </div>
      </div>
    </section>

    <!-- 2. 近期行程提醒（仅在有真实待支付/已确认预约时展示） -->
    <section v-if="activeBookings.length > 0" class="trip-section">
      <div class="section-head">
        <div class="section-title-group">
          <h2 class="section-title">近期运动行程</h2>
          <span class="section-sub">及时确认待支付预约，到场即可开练</span>
        </div>
        <el-button link type="primary" @click="router.push({ name: 'bookings' })">
          全部预约
          <el-icon><ArrowRight /></el-icon>
        </el-button>
      </div>

      <div class="trip-grid">
        <div
          v-for="item in activeBookings"
          :key="item.bookingId"
          class="svp-surface-card trip-card"
        >
          <img
            :src="getVenueCoverImage([item.sportTypeSnapshot])"
            alt=""
            class="trip-thumb"
          />
          <div class="trip-info">
            <div class="trip-top">
              <el-tag
                size="small"
                :type="BOOKING_STATUS_META[item.bookingStatus]?.type ?? 'info'"
              >
                {{ BOOKING_STATUS_META[item.bookingStatus]?.label ?? item.bookingStatus }}
              </el-tag>
              <span class="trip-date mono-text">
                {{ item.businessDate }} · {{ item.slotCount }} 小时
              </span>
            </div>
            <div class="trip-venue">{{ item.venueNameSnapshot }}</div>
            <div class="trip-court">
              {{ formatCourtDisplayName(item.sportTypeSnapshot, item.courtCodeSnapshot) }} ·
              <span class="mono-text">{{ formatConsumerPrice(item.quotedTotalAmount) }}</span>
            </div>
          </div>
          <el-button
            :type="item.bookingStatus === 'PENDING_PAYMENT' ? 'primary' : 'default'"
            size="small"
            class="trip-action-btn"
            @click="goToBookingAction(item)"
          >
            {{ item.bookingStatus === 'PENDING_PAYMENT' ? '立即支付' : '查看行程' }}
          </el-button>
        </div>
      </div>
    </section>

    <!-- 3. 精选运动场馆（真实接口数据） -->
    <section class="venues-section">
      <div class="section-head">
        <div class="section-title-group">
          <h2 class="section-title">精选运动场馆</h2>
          <span class="section-sub">挑选心仪运动空间，查看实时空闲时段</span>
        </div>
        <el-button link type="primary" @click="goSearchVenues()">
          浏览全部场馆
          <el-icon><ArrowRight /></el-icon>
        </el-button>
      </div>

      <div v-loading="loadingVenues" class="venues-grid-wrap">
        <el-empty
          v-if="!loadingVenues && featuredVenues.length === 0"
          description="暂无已开放的场馆，请稍后再来看看"
        />

        <div v-else class="venues-grid">
          <article
            v-for="venue in featuredVenues"
            :key="venue.venueId"
            class="svp-surface-card venue-card"
            role="button"
            tabindex="0"
            @click="goToVenueDetail(venue.venueId)"
            @keydown.enter.prevent="goToVenueDetail(venue.venueId)"
          >
            <div class="venue-cover-wrap">
              <img
                :src="getVenueCoverImage(venue.sportTypes)"
                :alt="venue.venueName"
                class="venue-cover-img"
              />
              <span
                class="cover-status-badge"
                :class="venue.venueStatus === 'OPEN' ? 'is-open' : 'is-paused'"
              >
                {{ venue.venueStatus === 'OPEN' ? '营业中' : '暂停营业' }}
              </span>
              <span class="cover-city-pill">
                <el-icon><Location /></el-icon>
                <span>{{ formatLocation(venue) }}</span>
              </span>
            </div>

            <div class="venue-card-body">
              <h3 class="venue-name">{{ venue.venueName }}</h3>
              <div class="venue-sports-row">
                <span
                  v-for="sport in venue.sportTypes.slice(0, 3)"
                  :key="sport"
                  class="sport-chip"
                >
                  {{ SPORT_TYPE_LABEL_MAP[sport] ?? sport }}
                </span>
              </div>
              <p class="venue-address">{{ venue.address }}</p>
              <div class="venue-card-foot">
                <span class="foot-hint">
                  {{ venue.venueStatus === 'OPEN' ? '支持线上选场预约' : '暂不开放线上预约' }}
                </span>
                <span class="foot-cta">
                  <span>{{ venue.venueStatus === 'OPEN' ? '立即预约' : '查看场馆' }}</span>
                  <el-icon><ArrowRight /></el-icon>
                </span>
              </div>
            </div>
          </article>
        </div>
      </div>
    </section>

    <!-- 4. 快捷服务与合作入驻条 -->
    <section class="quick-bar-section">
      <div class="quick-links-grid">
        <button type="button" class="svp-surface-card quick-entry" @click="router.push({ name: 'bookings' })">
          <span class="entry-icon is-green"><el-icon><Calendar /></el-icon></span>
          <span class="entry-text">
            <strong>我的预约</strong>
            <span>查看待支付及已确认场次安排</span>
          </span>
          <el-icon class="entry-arrow"><ArrowRight /></el-icon>
        </button>

        <button type="button" class="svp-surface-card quick-entry" @click="router.push({ name: 'orders' })">
          <span class="entry-icon is-dark"><el-icon><Tickets /></el-icon></span>
          <span class="entry-text">
            <strong>我的订单</strong>
            <span>管理待支付订单与历史消费账单</span>
          </span>
          <el-icon class="entry-arrow"><ArrowRight /></el-icon>
        </button>

        <button
          v-if="canShowMerchantEntry"
          type="button"
          class="svp-surface-card quick-entry"
          @click="merchantDialogVisible = true"
        >
          <span class="entry-icon is-energy"><el-icon><Shop /></el-icon></span>
          <span class="entry-text">
            <strong>
              {{
                !myMerchantApplication
                  ? '场馆合作入驻'
                  : myMerchantApplication.merchantStatus === 'PENDING'
                    ? '入驻审核中'
                    : myMerchantApplication.merchantStatus === 'REJECTED'
                      ? '入驻申请已驳回'
                      : myMerchantApplication.merchantStatus === 'ACTIVE'
                        ? '已开通商家资格（请重登）'
                        : '商家合作状态'
              }}
            </strong>
            <span>拥有运动场馆？申请入驻星动场开启线上经营</span>
          </span>
          <el-icon class="entry-arrow"><ArrowRight /></el-icon>
        </button>

        <button
          v-else-if="isMerchant"
          type="button"
          class="svp-surface-card quick-entry"
          @click="router.push(useMerchantStore().isDisabled ? '/merchant/appeals' : { name: 'merchant' })"
        >
          <span class="entry-icon is-energy"><el-icon><Shop /></el-icon></span>
          <span class="entry-text">
            <strong>
              {{ useMerchantStore().isDisabled ? '商家主体已停用（查看与申诉）' : '进入商家工作台' }}
            </strong>
            <span>
              {{
                useMerchantStore().isDisabled
                  ? `停用原因：${useMerchantStore().disableReason || '可点击查看详情并提交恢复申诉'}`
                  : '管理场馆、场地排期、分时价格与商家订单'
              }}
            </span>
          </span>
          <el-icon class="entry-arrow"><ArrowRight /></el-icon>
        </button>

        <button
          v-else-if="isAdmin"
          type="button"
          class="svp-surface-card quick-entry"
          @click="router.push({ name: 'admin' })"
        >
          <span class="entry-icon is-energy"><el-icon><Setting /></el-icon></span>
          <span class="entry-text">
            <strong>进入平台管理后台</strong>
            <span>商家与场馆审核、账号管控与订单查看</span>
          </span>
          <el-icon class="entry-arrow"><ArrowRight /></el-icon>
        </button>
      </div>
    </section>

    <MerchantApplicationDialog
      v-model="merchantDialogVisible"
      :application="myMerchantApplication"
      @success="handleMerchantApplicationSuccess"
    />
  </div>
</template>

<style scoped>
.home-page {
  display: flex;
  flex-direction: column;
  gap: 28px;
}

/* ===== Hero ===== */
.hero-banner {
  position: relative;
  overflow: hidden;
  border-radius: var(--svp-radius-xl);
  background-color: var(--svp-ink);
  min-height: 310px;
  padding: 36px 38px;
  display: flex;
  align-items: center;
  box-shadow: var(--svp-shadow-md);
}

.hero-bg-img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  opacity: 0.48;
}

.hero-overlay {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    95deg,
    rgba(17, 19, 24, 0.94) 0%,
    rgba(17, 19, 24, 0.78) 55%,
    rgba(17, 19, 24, 0.45) 100%
  );
}

.hero-content {
  position: relative;
  z-index: 2;
  max-width: 660px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.hero-kicker {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 500;
  color: rgba(248, 250, 252, 0.86);
}

.kicker-dot {
  width: 8px;
  height: 8px;
  border-radius: 999px;
  background-color: var(--svp-primary);
}

.hero-title {
  margin: 0;
  font-size: 34px;
  font-weight: 800;
  line-height: 1.2;
  letter-spacing: -0.01em;
  color: #ffffff;
}

.hero-subtitle {
  margin: 0;
  font-size: 14.5px;
  line-height: 1.65;
  color: rgba(248, 250, 252, 0.78);
}

.hero-search-row {
  margin-top: 4px;
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.hero-search-input {
  flex: 1 1 320px;
}

.hero-search-btn {
  height: 40px;
  padding: 0 22px;
  font-weight: 600;
}

.hero-sport-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 2px;
}

.hero-sport-pill {
  border: 1px solid rgba(255, 255, 255, 0.2);
  background: rgba(255, 255, 255, 0.1);
  backdrop-filter: blur(6px);
  color: #f8fafc;
  font-family: inherit;
  font-size: 12.5px;
  font-weight: 500;
  padding: 5px 14px;
  border-radius: 999px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.hero-sport-pill:hover {
  background: var(--svp-primary);
  border-color: var(--svp-primary);
  color: #ffffff;
}

/* ===== Section Header ===== */
.section-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}

.section-title-group {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 10px;
}

.section-title {
  margin: 0;
  font-size: 20px;
  font-weight: 700;
  color: var(--svp-ink);
}

.section-sub {
  font-size: 13px;
  color: var(--svp-text-muted);
}

/* ===== 近期行程 ===== */
.trip-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
  gap: 14px;
}

.trip-card {
  padding: 14px 16px;
  display: flex;
  align-items: center;
  gap: 14px;
}

.trip-thumb {
  width: 68px;
  height: 52px;
  border-radius: var(--svp-radius-md);
  object-fit: cover;
  flex-shrink: 0;
}

.trip-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.trip-top {
  display: flex;
  align-items: center;
  gap: 8px;
}

.trip-date {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.trip-venue {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--svp-ink);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.trip-court {
  font-size: 12.5px;
  color: var(--svp-text-secondary);
}

.trip-action-btn {
  flex-shrink: 0;
}

/* ===== 精选场馆卡片 ===== */
.venues-grid-wrap {
  min-height: 200px;
}

.venues-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 18px;
}

.venue-card {
  overflow: hidden;
  display: flex;
  flex-direction: column;
  cursor: pointer;
  transition: transform 0.18s ease, box-shadow 0.18s ease, border-color 0.18s ease;
}

.venue-card:hover,
.venue-card:focus-visible {
  outline: none;
  transform: translateY(-3px);
  box-shadow: var(--svp-shadow-md);
  border-color: var(--svp-primary-border);
}

.venue-cover-wrap {
  position: relative;
  aspect-ratio: 16 / 10;
  overflow: hidden;
  background-color: var(--svp-ink);
}

.venue-cover-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
  transition: transform 0.3s ease;
}

.venue-card:hover .venue-cover-img {
  transform: scale(1.03);
}

.cover-status-badge {
  position: absolute;
  top: 12px;
  right: 12px;
  padding: 3px 10px;
  border-radius: 999px;
  font-size: 11.5px;
  font-weight: 600;
  backdrop-filter: blur(8px);
}

.cover-status-badge.is-open {
  background: rgba(0, 181, 120, 0.9);
  color: #ffffff;
}

.cover-status-badge.is-paused {
  background: rgba(17, 19, 24, 0.72);
  color: #f1f5f9;
}

.cover-city-pill {
  position: absolute;
  left: 12px;
  bottom: 10px;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 9px;
  border-radius: 999px;
  background: rgba(17, 19, 24, 0.68);
  backdrop-filter: blur(8px);
  color: #f8fafc;
  font-size: 11.5px;
}

.venue-card-body {
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  flex: 1;
}

.venue-name {
  margin: 0;
  font-size: 16.5px;
  font-weight: 700;
  color: var(--svp-ink);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.venue-sports-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.sport-chip {
  font-size: 11.5px;
  font-weight: 500;
  padding: 2px 8px;
  border-radius: var(--svp-radius-sm);
  background: var(--svp-bg-subtle);
  color: var(--svp-text-secondary);
}

.venue-address {
  margin: 0;
  font-size: 12.5px;
  color: var(--svp-text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.venue-card-foot {
  margin-top: auto;
  padding-top: 10px;
  border-top: 1px solid var(--svp-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12.5px;
}

.foot-hint {
  color: var(--svp-text-muted);
}

.foot-cta {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-weight: 600;
  color: var(--svp-primary-hover);
}

/* ===== 快捷功能入口 ===== */
.quick-links-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}

.quick-entry {
  border: 1px solid var(--svp-border);
  padding: 16px 18px;
  display: flex;
  align-items: center;
  gap: 14px;
  text-align: left;
  font-family: inherit;
  cursor: pointer;
  transition: border-color 0.15s ease, transform 0.15s ease, box-shadow 0.15s ease;
}

.quick-entry:hover {
  border-color: var(--svp-primary);
  transform: translateY(-2px);
  box-shadow: var(--svp-shadow-sm);
}

.entry-icon {
  width: 42px;
  height: 42px;
  border-radius: var(--svp-radius-md);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 19px;
  flex-shrink: 0;
}

.entry-icon.is-green {
  background: var(--svp-primary-soft);
  color: var(--svp-primary-hover);
}

.entry-icon.is-dark {
  background: var(--svp-bg-subtle);
  color: var(--svp-ink);
}

.entry-icon.is-energy {
  background: var(--svp-energy-soft);
  color: var(--svp-energy);
}

.entry-text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.entry-text strong {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--svp-ink);
}

.entry-text span {
  font-size: 12px;
  color: var(--svp-text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.entry-arrow {
  color: var(--svp-text-muted);
}

@media (max-width: 1024px) {
  .venues-grid,
  .quick-links-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 680px) {
  .hero-banner {
    padding: 26px 22px;
  }

  .hero-title {
    font-size: 26px;
  }

  .venues-grid,
  .quick-links-grid {
    grid-template-columns: 1fr;
  }
}
</style>

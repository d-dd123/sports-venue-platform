<script setup lang="ts">
import { useRouter } from 'vue-router';
import {
  Calendar,
  ChevronRight,
  Clock,
  ReceiptText,
  Search,
  ShieldCheck,
  Store,
} from 'lucide-vue-next';
import { HERO_DAYLIGHT_PHOTO } from '@/domain/venueMedia';
import MerchantApplicationDialog from '@/components/merchant/MerchantApplicationDialog.vue';
import {
  AppButton,
  AppEmptyState,
  AppErrorState,
  AppInput,
  AppSkeleton,
  StatusBadge,
} from '@/components/ui';
import { VenueCard, VenueMediaFrame } from '@/components/v2';
import { useConsumerDashboard } from '@/composables/useConsumerDashboard';
import { BOOKING_STATUS_SPEC } from '@/domain/statusRegistry';
import { formatCourtDisplayName } from '@/types/court';
import { SPORT_TYPE_OPTIONS } from '@/types/venue';
import { formatCountdown, formatCurrency } from '@/utils/formatters';

const router = useRouter();
const {
  searchKeyword,
  loadingVenues,
  venuesError,
  featuredVenues,
  activeBookings,
  merchantDrawerOpen,
  myMerchantApplication,
  merchantStore,
  isMerchant,
  isAdmin,
  canShowMerchantEntry,
  getRemainingMs,
  goSearchVenues,
  goToBookingAction,
  loadHomeData,
  handleMerchantApplicationSuccess,
} = useConsumerDashboard();
</script>

<template>
  <div class="space-y-12">
    <!-- 1. Daylight Architectural Hero & Instant Venue Discovery (12 cols, zero dark overlay) -->
    <section class="grid grid-cols-12 items-center gap-10" aria-label="快捷检索场馆">
      <div class="col-span-6 space-y-6">
        <div class="space-y-3">
          <h1 class="text-[32px] font-semibold tracking-[-0.02em] leading-[1.25] text-ink">
            选一座好场，按小时开练
          </h1>
          <p class="max-w-[52ch] text-[15px] leading-[1.6] text-ink-secondary">
            实时浏览城市场馆今起 30 天营业排期与逐小时分时报价，支持提前 7 天在线连续锁场，无需电话反复确认空位。
          </p>
        </div>

        <!-- Search Input Row -->
        <form class="flex items-center gap-3" @submit.prevent="goSearchVenues()">
          <div class="flex-1 min-w-0">
            <AppInput
              v-model="searchKeyword"
              size="lg"
              placeholder="输入场馆名称（如：星跃羽球中心）"
              clearable
              @enter="goSearchVenues()"
            >
              <template #prefix>
                <Search class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
              </template>
            </AppInput>
          </div>
          <AppButton type="submit" variant="primary" size="lg">
            寻找场馆
          </AppButton>
        </form>

        <!-- 8 Sport Type Quick Pills -->
        <div class="space-y-2">
          <div class="text-xs font-medium text-ink-muted">按运动项目快速浏览</div>
          <div class="flex flex-wrap items-center gap-2">
            <button
              v-for="opt in SPORT_TYPE_OPTIONS"
              :key="opt.value"
              type="button"
              class="inline-flex h-8 items-center rounded-control border border-border-default bg-surface px-3 text-xs font-medium text-ink-secondary transition-colors duration-120 hover:border-brand hover:bg-brand-soft hover:text-brand"
              @click="goSearchVenues(opt.value)"
            >
              {{ opt.label }}
            </button>
          </div>
        </div>
      </div>

      <div class="col-span-6">
        <div class="overflow-hidden rounded-overlay border border-border-subtle bg-surface">
          <img
            :src="HERO_DAYLIGHT_PHOTO"
            alt="自然采光现代室内综合运动场馆实景"
            class="aspect-[16/9] w-full object-cover object-center"
          />
        </div>
      </div>
    </section>

    <!-- 2. Upcoming Active Trips (Conditional — only when real active bookings exist) -->
    <section v-if="activeBookings.length > 0" class="space-y-4" aria-label="近期运动行程">
      <div class="flex items-end justify-between gap-4">
        <div>
          <h2 class="text-[20px] font-semibold tracking-[-0.015em] text-ink">近期运动行程</h2>
          <p class="mt-0.5 text-[13px] text-ink-muted">
            及时完成待支付场次结算，或随时查看已确认预约明细
          </p>
        </div>
        <router-link
          to="/bookings"
          class="inline-flex items-center gap-1 text-[13px] font-medium text-brand hover:underline underline-offset-4"
        >
          <span>查看全部预约</span>
          <ChevronRight class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
        </router-link>
      </div>

      <div class="grid grid-cols-2 gap-4">
        <article
          v-for="item in activeBookings"
          :key="item.bookingId"
          class="flex items-center gap-4 rounded-card border border-border-subtle bg-surface p-4"
        >
          <div class="w-24 shrink-0">
            <VenueMediaFrame
              :venue-id="item.venueId"
              :sport-type="item.sportTypeSnapshot"
              :alt="item.venueNameSnapshot"
              aspect="4/3"
              rounded="control"
            />
          </div>

          <div class="min-w-0 flex-1 space-y-1.5">
            <div class="flex items-center gap-2">
              <StatusBadge :spec="BOOKING_STATUS_SPEC[item.bookingStatus]" compact />
              <span
                v-if="item.bookingStatus === 'PENDING_PAYMENT' && getRemainingMs(item.holdExpiresAt) > 0"
                class="inline-flex items-center gap-1 text-xs font-medium text-status-warning-text num-tabular"
              >
                <Clock class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
                <span>剩余 {{ formatCountdown(getRemainingMs(item.holdExpiresAt)) }}</span>
              </span>
              <span v-else class="text-xs text-ink-muted num-tabular">
                {{ item.businessDate }} · {{ item.slotCount }} 小时
              </span>
            </div>

            <div class="text-[15px] font-semibold text-ink truncate" :title="item.venueNameSnapshot">
              {{ item.venueNameSnapshot }}
            </div>

            <div class="flex items-center gap-3 text-xs text-ink-secondary">
              <span class="truncate">
                {{ formatCourtDisplayName(item.sportTypeSnapshot, item.courtCodeSnapshot) }}
              </span>
              <span class="num-tabular font-semibold text-ink">
                {{ formatCurrency(item.quotedTotalAmount) }}
              </span>
            </div>
          </div>

          <AppButton
            :variant="item.bookingStatus === 'PENDING_PAYMENT' ? 'primary' : 'secondary'"
            size="sm"
            @click="goToBookingAction(item)"
          >
            {{ item.bookingStatus === 'PENDING_PAYMENT' ? '立即支付' : '查看行程' }}
          </AppButton>
        </article>
      </div>
    </section>

    <!-- 3. Featured Venues Gallery (3-col grid with real Loading / Error / Empty states) -->
    <section class="space-y-4" aria-label="精选运动场馆">
      <div class="flex items-end justify-between gap-4">
        <div>
          <h2 class="text-[20px] font-semibold tracking-[-0.015em] text-ink">精选运动场馆</h2>
          <p class="mt-0.5 text-[13px] text-ink-muted">
            营业中场馆优先展示，点击直接进入二维时段矩阵选场
          </p>
        </div>
        <button
          type="button"
          class="inline-flex items-center gap-1 text-[13px] font-medium text-brand hover:underline underline-offset-4"
          @click="goSearchVenues()"
        >
          <span>浏览全部场馆</span>
          <ChevronRight class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
        </button>
      </div>

      <!-- Loading Skeleton (6 equal-ratio cards) -->
      <div v-if="loadingVenues" class="grid grid-cols-3 gap-6">
        <div
          v-for="idx in 6"
          :key="idx"
          class="overflow-hidden rounded-card border border-border-subtle bg-surface"
        >
          <AppSkeleton height="210px" rounded="sm" />
          <div class="space-y-3 p-4">
            <AppSkeleton width="65%" height="18px" />
            <AppSkeleton width="85%" height="14px" />
            <div class="flex gap-2">
              <AppSkeleton width="56px" height="22px" />
              <AppSkeleton width="56px" height="22px" />
            </div>
            <AppSkeleton width="100%" height="32px" />
          </div>
        </div>
      </div>

      <!-- Error State with Retry -->
      <AppErrorState
        v-else-if="venuesError"
        variant="card"
        title="精选场馆加载失败"
        :description="venuesError"
        retry-text="重新加载场馆"
        @retry="loadHomeData"
      />

      <!-- Empty State -->
      <AppEmptyState
        v-else-if="featuredVenues.length === 0"
        title="暂无可浏览的运动场馆"
        description="平台场馆陆续接入中，您也可以进入找场馆页刷新查看最新开放列表。"
      >
        <template #actions>
          <AppButton variant="secondary" @click="loadHomeData">刷新列表</AppButton>
        </template>
      </AppEmptyState>

      <!-- Real Venue Cards -->
      <div v-else class="grid grid-cols-3 gap-6">
        <VenueCard
          v-for="venue in featuredVenues"
          :key="venue.venueId"
          :venue="venue"
        />
      </div>
    </section>

    <!-- 4. Quiet Service & Portal Entry Strip (3 cols, crisp 1px border, zero bloat) -->
    <section class="border-t border-border-subtle pt-8" aria-label="快捷服务入口">
      <div class="grid grid-cols-3 gap-4">
        <router-link
          to="/bookings"
          class="group flex items-center gap-4 rounded-card border border-border-subtle bg-surface p-5 transition-colors duration-120 hover:border-border-strong hover:bg-surface-subtle"
        >
          <span class="flex h-10 w-10 shrink-0 items-center justify-center rounded-control border border-border-subtle bg-surface-subtle text-ink-secondary group-hover:text-brand">
            <Calendar class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
          </span>
          <div class="min-w-0 flex-1">
            <div class="text-sm font-semibold text-ink">我的预约</div>
            <div class="mt-0.5 text-xs text-ink-muted truncate">查看全部待支付与已确认场次</div>
          </div>
          <ChevronRight class="h-4 w-4 shrink-0 text-ink-muted group-hover:text-ink" :stroke-width="1.5" aria-hidden="true" />
        </router-link>

        <router-link
          to="/orders"
          class="group flex items-center gap-4 rounded-card border border-border-subtle bg-surface p-5 transition-colors duration-120 hover:border-border-strong hover:bg-surface-subtle"
        >
          <span class="flex h-10 w-10 shrink-0 items-center justify-center rounded-control border border-border-subtle bg-surface-subtle text-ink-secondary group-hover:text-brand">
            <ReceiptText class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
          </span>
          <div class="min-w-0 flex-1">
            <div class="text-sm font-semibold text-ink">我的订单</div>
            <div class="mt-0.5 text-xs text-ink-muted truncate">跟踪支付状态、账单快照与全额退款</div>
          </div>
          <ChevronRight class="h-4 w-4 shrink-0 text-ink-muted group-hover:text-ink" :stroke-width="1.5" aria-hidden="true" />
        </router-link>

        <!-- Dynamic Role / Merchant Onboarding Entry -->
        <button
          v-if="canShowMerchantEntry"
          type="button"
          class="group flex items-center gap-4 rounded-card border border-border-subtle bg-surface p-5 text-left transition-colors duration-120 hover:border-border-strong hover:bg-surface-subtle"
          @click="merchantDrawerOpen = true"
        >
          <span class="flex h-10 w-10 shrink-0 items-center justify-center rounded-control border border-border-subtle bg-surface-subtle text-ink-secondary group-hover:text-brand">
            <Store class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
          </span>
          <div class="min-w-0 flex-1">
            <div class="text-sm font-semibold text-ink truncate">
              {{
                !myMerchantApplication
                  ? '场馆合作入驻'
                  : myMerchantApplication.merchantStatus === 'PENDING'
                    ? '商家入驻审核中'
                    : myMerchantApplication.merchantStatus === 'REJECTED'
                      ? '入驻申请已驳回（点击重申）'
                      : myMerchantApplication.merchantStatus === 'ACTIVE'
                        ? '已开通商家资格（请重登）'
                        : '商家合作状态'
              }}
            </div>
            <div class="mt-0.5 text-xs text-ink-muted truncate">
              拥有运动场馆？提交入驻申请即可上线排期与定价
            </div>
          </div>
          <ChevronRight class="h-4 w-4 shrink-0 text-ink-muted group-hover:text-ink" :stroke-width="1.5" aria-hidden="true" />
        </button>

        <button
          v-else-if="isMerchant"
          type="button"
          class="group flex items-center gap-4 rounded-card border border-border-subtle bg-surface p-5 text-left transition-colors duration-120 hover:border-border-strong hover:bg-surface-subtle"
          @click="router.push(merchantStore.isDisabled ? '/merchant/appeals' : { name: 'merchant' })"
        >
          <span
            :class="[
              'flex h-10 w-10 shrink-0 items-center justify-center rounded-control border',
              merchantStore.isDisabled
                ? 'border-status-danger-border bg-status-danger-bg text-status-danger-text'
                : 'border-border-subtle bg-surface-subtle text-ink-secondary group-hover:text-brand',
            ]"
          >
            <Store class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
          </span>
          <div class="min-w-0 flex-1">
            <div class="text-sm font-semibold text-ink truncate">
              {{ merchantStore.isDisabled ? '商家主体已停用（查看与申诉）' : '进入商家工作台' }}
            </div>
            <div class="mt-0.5 text-xs text-ink-muted truncate">
              {{
                merchantStore.isDisabled
                  ? `停用原因：${merchantStore.disableReason || '点击查看详情并提交恢复申诉'}`
                  : '管理名下场馆、场地排期、分时价格与商家订单'
              }}
            </div>
          </div>
          <ChevronRight class="h-4 w-4 shrink-0 text-ink-muted group-hover:text-ink" :stroke-width="1.5" aria-hidden="true" />
        </button>

        <button
          v-else-if="isAdmin"
          type="button"
          class="group flex items-center gap-4 rounded-card border border-border-subtle bg-surface p-5 text-left transition-colors duration-120 hover:border-border-strong hover:bg-surface-subtle"
          @click="router.push({ name: 'admin' })"
        >
          <span class="flex h-10 w-10 shrink-0 items-center justify-center rounded-control border border-border-subtle bg-surface-subtle text-ink-secondary group-hover:text-brand">
            <ShieldCheck class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
          </span>
          <div class="min-w-0 flex-1">
            <div class="text-sm font-semibold text-ink">进入平台管理台</div>
            <div class="mt-0.5 text-xs text-ink-muted truncate">
              商家与场馆审核、治理申诉仲裁、用户与平台订单监控
            </div>
          </div>
          <ChevronRight class="h-4 w-4 shrink-0 text-ink-muted group-hover:text-ink" :stroke-width="1.5" aria-hidden="true" />
        </button>
      </div>
    </section>

    <!-- Merchant Application Right Drawer -->
    <MerchantApplicationDialog
      v-model="merchantDrawerOpen"
      :application="myMerchantApplication"
      @success="handleMerchantApplicationSuccess"
    />
  </div>
</template>

<script setup lang="ts">
import {
  AlertCircle,
  ArrowLeft,
  Calendar,
  CheckCircle2,
  Clock,
  Copy,
  Info,
  RefreshCw,
} from 'lucide-vue-next';
import {
  AppButton,
  AppConfirmModal,
  AppErrorState,
  AppInlineAlert,
  AppSkeleton,
  StatusBadge,
} from '@/components/ui';
import { AuditTimeline, VenueMediaFrame } from '@/components/v2';
import { useOrderDetail } from '@/composables/useOrderDetail';
import {
  BOOKING_STATUS_SPEC,
  REFUND_CHANNEL_SPEC_LABEL,
  REFUND_STATUS_SPEC,
} from '@/domain/statusRegistry';
import { formatUtcDateTimeInZone, formatUtcSlotInVenueZone } from '@/types/booking';
import { formatCourtDisplayName } from '@/types/court';
import { SPORT_TYPE_LABEL_MAP } from '@/types/venue';
import { formatCurrency } from '@/utils/formatters';

const {
  loading,
  loadingBooking,
  payingOrder,
  cancellingOrder,
  cancellingPaidBooking,
  errorMessage,
  bookingError,
  order,
  booking,
  remainingSeconds,
  countdownText,
  isOrderRefunded,
  isPostPayCancelConverging,
  primaryRefundRecord,
  compositeOrderSpec,
  paidCancelEligibility,
  heroState,
  timelineItems,
  payConfirmOpen,
  cancelOrderConfirmOpen,
  cancelPaidBookingConfirmOpen,
  refreshOrderAndBooking,
  retryBookingSync,
  executePayOrder,
  executeCancelOrder,
  executeCancelPaidBooking,
  copyOrderNo,
  goToOrders,
  goToBookings,
  goToVenue,
} = useOrderDetail();

const heroAccentClasses = {
  pending: 'border-l-status-warning-dot',
  confirming: 'border-l-status-info-dot',
  confirmed: 'border-l-status-success-dot',
  danger: 'border-l-status-danger-dot',
  closed: 'border-l-border-strong',
} as const;

const heroIconClasses = {
  pending: 'bg-status-warning-bg text-status-warning-text border-status-warning-border',
  confirming: 'bg-status-info-bg text-status-info-text border-status-info-border',
  confirmed: 'bg-status-success-bg text-status-success-text border-status-success-border',
  danger: 'bg-status-danger-bg text-status-danger-text border-status-danger-border',
  closed: 'bg-status-neutral-bg text-status-neutral-text border-status-neutral-border',
} as const;
</script>

<template>
  <div class="space-y-6">
    <!-- Top Back & Actions Bar -->
    <div class="flex items-center justify-between gap-4">
      <button
        type="button"
        class="inline-flex items-center gap-1.5 text-[13px] font-medium text-ink-secondary hover:text-ink transition-colors"
        @click="goToOrders"
      >
        <ArrowLeft class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
        <span>返回我的订单</span>
      </button>

      <div class="flex items-center gap-2.5">
        <AppButton variant="ghost" size="sm" @click="goToBookings">我的预约</AppButton>
        <AppButton
          variant="secondary"
          size="sm"
          :loading="loading || loadingBooking"
          @click="refreshOrderAndBooking()"
        >
          <template #icon>
            <RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
          </template>
          刷新状态
        </AppButton>
      </div>
    </div>

    <!-- Loading Skeleton -->
    <div v-if="loading" class="space-y-5">
      <AppSkeleton height="104px" rounded="lg" />
      <div class="grid grid-cols-12 gap-6">
        <div class="col-span-8 space-y-4">
          <AppSkeleton height="148px" rounded="lg" />
          <AppSkeleton height="220px" rounded="lg" />
        </div>
        <div class="col-span-4 space-y-4">
          <AppSkeleton height="240px" rounded="lg" />
        </div>
      </div>
    </div>

    <!-- Error State -->
    <AppErrorState
      v-else-if="errorMessage"
      variant="card"
      title="无法加载订单详情"
      :description="errorMessage"
      retry-text="重试加载"
      @retry="refreshOrderAndBooking()"
    >
      <template #actions>
        <AppButton variant="secondary" @click="goToOrders">返回我的订单</AppButton>
      </template>
    </AppErrorState>

    <!-- Main Transaction Detail (Full-width Daylight Status Banner + 8:4 Split Workbench) -->
    <template v-else-if="order">
      <!-- 1. Daylight Semantic Status Banner -->
      <section
        :class="[
          'flex items-center justify-between gap-6 rounded-card border border-border-subtle border-l-4 bg-surface px-6 py-5',
          heroAccentClasses[heroState.tone],
        ]"
      >
        <div class="flex items-start gap-4 min-w-0 flex-1">
          <div
            :class="[
              'flex h-11 w-11 shrink-0 items-center justify-center rounded-control border',
              heroIconClasses[heroState.tone],
            ]"
          >
            <CheckCircle2 v-if="heroState.tone === 'confirmed'" class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
            <Clock v-else-if="heroState.tone === 'pending'" class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
            <AlertCircle v-else-if="heroState.tone === 'danger' || heroState.tone === 'confirming'" class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
            <Info v-else class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
          </div>

          <div class="min-w-0 space-y-1">
            <div class="flex items-center gap-2.5 flex-wrap">
              <h1 class="text-[22px] font-semibold tracking-[-0.015em] text-ink">
                {{ heroState.title }}
              </h1>
              <StatusBadge v-if="compositeOrderSpec" :spec="compositeOrderSpec" />
              <StatusBadge
                v-if="
                  booking &&
                  (!compositeOrderSpec ||
                    BOOKING_STATUS_SPEC[booking.bookingStatus].label !== compositeOrderSpec.label) &&
                  !(order.orderStatus === 'CLOSED' && booking.bookingStatus === 'PENDING_PAYMENT')
                "
                :spec="BOOKING_STATUS_SPEC[booking.bookingStatus]"
              />
              <StatusBadge
                v-else-if="order.orderStatus === 'CLOSED' && booking?.bookingStatus === 'PENDING_PAYMENT'"
                label="场地释放同步中"
                tone="info"
                show-dot
              />
            </div>
            <p class="text-sm text-ink-secondary leading-relaxed">
              {{ heroState.subtitle }}
            </p>
          </div>
        </div>

        <div
          v-if="order.orderStatus === 'PENDING_PAYMENT'"
          class="shrink-0 text-right pl-6 border-l border-border-subtle"
        >
          <div class="text-xs text-ink-muted">剩余支付时间</div>
          <div class="mt-0.5 text-[28px] font-semibold leading-tight text-status-warning-text num-tabular">
            {{ countdownText }}
          </div>
        </div>

        <div v-else class="shrink-0 text-right pl-6 border-l border-border-subtle">
          <div class="text-xs text-ink-muted">
            {{ order.orderStatus === 'PAID' ? '实付总额' : '订单金额' }}
          </div>
          <div class="mt-0.5 text-[26px] font-semibold leading-tight text-ink num-tabular">
            {{ formatCurrency(order.totalAmount) }}
          </div>
        </div>
      </section>

      <!-- Explicit Booking Sync Error Banner (Fixes D-06 silent swallow) -->
      <AppInlineAlert
        v-if="bookingError"
        tone="warning"
        title="关联预约状态暂未同步成功"
        :description="bookingError"
      >
        <template #actions>
          <AppButton size="sm" variant="secondary" :loading="loadingBooking" @click="retryBookingSync">
            重试同步
          </AppButton>
        </template>
      </AppInlineAlert>

      <!-- 2. 8:4 Split Transaction & Policy Grid -->
      <div class="grid grid-cols-12 items-start gap-6">
        <!-- Left 8 Cols: Voucher, Slot Price Snapshots, Payment/Refund Summary, Audit Timeline -->
        <div class="col-span-8 space-y-5">
          <!-- Venue & Court Voucher Card -->
          <section class="rounded-card border border-border-subtle bg-surface p-5">
            <div class="flex items-center gap-5">
              <div class="w-[120px] shrink-0">
                <VenueMediaFrame
                  :venue-id="order.venueId"
                  :sport-type="order.sportTypeSnapshot"
                  :alt="order.venueNameSnapshot"
                  aspect="4/3"
                  rounded="control"
                />
              </div>

              <div class="min-w-0 flex-1 space-y-2">
                <div class="flex items-center gap-2">
                  <span class="inline-flex h-[22px] items-center rounded-badge border border-border-subtle bg-surface-subtle px-2 text-xs font-medium text-ink-secondary">
                    {{ SPORT_TYPE_LABEL_MAP[order.sportTypeSnapshot] ?? order.sportTypeSnapshot }}
                  </span>
                </div>
                <button
                  type="button"
                  class="block text-lg font-semibold text-ink hover:text-brand text-left truncate transition-colors"
                  @click="goToVenue"
                >
                  {{ order.venueNameSnapshot }}
                </button>
                <dl class="grid grid-cols-3 gap-4 pt-1 text-xs">
                  <div>
                    <dt class="text-ink-muted">预订场地</dt>
                    <dd class="mt-0.5 font-semibold text-ink">
                      {{ formatCourtDisplayName(order.sportTypeSnapshot, order.courtCodeSnapshot) }}
                    </dd>
                  </div>
                  <div>
                    <dt class="text-ink-muted">预约日期</dt>
                    <dd class="mt-0.5 font-semibold text-ink num-tabular">{{ order.businessDate }}</dd>
                  </div>
                  <div>
                    <dt class="text-ink-muted">预约时长</dt>
                    <dd class="mt-0.5 font-semibold text-ink num-tabular">共 {{ order.slotCount }} 小时</dd>
                  </div>
                </dl>
              </div>

              <AppButton variant="secondary" size="sm" @click="goToVenue">
                查看场馆
              </AppButton>
            </div>
          </section>

          <!-- Price Snapshots Ledger -->
          <section class="rounded-card border border-border-subtle bg-surface p-5 space-y-4">
            <div class="flex items-center justify-between">
              <h2 class="flex items-center gap-2 text-base font-semibold text-ink">
                <Calendar class="h-4 w-4 text-ink-muted" :stroke-width="1.5" aria-hidden="true" />
                <span>预约时段与逐片价格快照</span>
              </h2>
              <span class="text-xs text-ink-muted num-tabular">
                共 {{ order.priceSnapshots.length }} 个整点时段
              </span>
            </div>

            <div class="divide-y divide-border-subtle border-y border-border-subtle">
              <div
                v-for="slot in order.priceSnapshots"
                :key="slot.snapshotId"
                class="flex items-center justify-between py-3 text-sm"
              >
                <div class="flex items-center gap-3">
                  <span class="text-xs text-ink-muted num-tabular">{{ order.businessDate }}</span>
                  <span class="font-medium text-ink num-tabular">
                    {{ formatUtcSlotInVenueZone(slot.slotStartAtUtc, slot.slotEndAtUtc, order.venueZoneId) }}
                  </span>
                </div>
                <span class="font-semibold text-ink num-tabular">
                  {{ formatCurrency(slot.unitAmount) }}
                </span>
              </div>
            </div>

            <div class="flex items-center justify-between pt-1">
              <span class="text-sm font-medium text-ink-secondary">
                {{ order.orderStatus === 'PAID' ? '实付总额' : '应付总额' }}
              </span>
              <span class="text-2xl font-semibold text-ink num-tabular">
                {{ formatCurrency(order.totalAmount) }}
              </span>
            </div>
          </section>

          <!-- Payment & Refund Summary (when PAID) -->
          <section
            v-if="order.orderStatus === 'PAID'"
            class="rounded-card border border-border-subtle bg-surface p-5 space-y-4"
          >
            <div class="flex items-center justify-between">
              <h2 class="text-base font-semibold text-ink">
                {{ isOrderRefunded || primaryRefundRecord ? '支付与退款明细' : '支付凭证摘要' }}
              </h2>
              <StatusBadge
                v-if="primaryRefundRecord"
                :spec="REFUND_STATUS_SPEC[primaryRefundRecord.refundStatus]"
              />
              <StatusBadge
                v-else-if="isPostPayCancelConverging || order.refundStatus === 'REFUNDING'"
                label="取消退款处理中"
                tone="warning"
                show-dot
              />
            </div>

            <dl class="grid grid-cols-3 gap-4 rounded-control border border-border-subtle bg-surface-subtle p-4 text-xs">
              <div>
                <dt class="text-ink-muted">原支付金额</dt>
                <dd class="mt-1 text-sm font-semibold text-ink num-tabular">
                  {{ formatCurrency(order.totalAmount) }}
                </dd>
              </div>
              <div>
                <dt class="text-ink-muted">支付完成时间</dt>
                <dd class="mt-1 text-sm font-medium text-ink num-tabular">
                  {{ formatUtcDateTimeInZone(order.paidAt, order.venueZoneId) }}
                </dd>
              </div>
              <div>
                <dt class="text-ink-muted">退款状态</dt>
                <dd class="mt-1 text-sm font-medium text-ink">
                  {{
                    order.refundStatus === 'REFUNDED'
                      ? '全额退款成功'
                      : order.refundStatus === 'REFUNDING'
                        ? '退款处理中'
                        : order.refundStatus === 'FAILED'
                          ? '退款异常'
                          : '未申请退款'
                  }}
                </dd>
              </div>

              <template v-if="isOrderRefunded || primaryRefundRecord">
                <div>
                  <dt class="text-ink-muted">退款金额</dt>
                  <dd class="mt-1 text-sm font-semibold text-ink num-tabular">
                    {{ formatCurrency(order.refundedAmount ?? primaryRefundRecord?.amount ?? order.totalAmount) }}
                  </dd>
                </div>
                <div>
                  <dt class="text-ink-muted">退款去向</dt>
                  <dd class="mt-1 text-sm font-medium text-ink">
                    {{
                      REFUND_CHANNEL_SPEC_LABEL[primaryRefundRecord?.refundChannel || 'ORIGINAL_SIMULATED'] ??
                      '原路退回'
                    }}
                  </dd>
                </div>
                <div>
                  <dt class="text-ink-muted">退款完成时间</dt>
                  <dd class="mt-1 text-sm font-medium text-ink num-tabular">
                    {{ formatUtcDateTimeInZone(order.refundedAt ?? primaryRefundRecord?.completedAt, order.venueZoneId) }}
                  </dd>
                </div>
                <div v-if="primaryRefundRecord" class="col-span-3 pt-2 border-t border-border-subtle flex items-center justify-between">
                  <span class="text-ink-muted">退款单号</span>
                  <span class="font-mono-code text-ink">{{ primaryRefundRecord.refundNo }}</span>
                </div>
              </template>
            </dl>
          </section>

          <!-- Real Transaction Lifecycle Timeline (surfaces payments[] + refunds[]) -->
          <section class="rounded-card border border-border-subtle bg-surface p-5 space-y-4">
            <div class="flex items-center justify-between">
              <h2 class="text-base font-semibold text-ink">交易与状态流水</h2>
              <span class="text-xs text-ink-muted num-tabular">共 {{ timelineItems.length }} 条节点</span>
            </div>
            <AuditTimeline :items="timelineItems" />
          </section>
        </div>

        <!-- Right 4 Cols: Sticky Action & Policy Panel (replaces old black bar) -->
        <aside class="col-span-4 sticky top-[80px] space-y-4">
          <!-- Action Card: Pending Payment -->
          <section
            v-if="order.orderStatus === 'PENDING_PAYMENT'"
            class="rounded-card border border-border-default bg-surface p-5 space-y-4"
            :style="{ boxShadow: 'var(--shadow-xs)' }"
          >
            <div class="flex items-baseline justify-between border-b border-border-subtle pb-4">
              <span class="text-sm font-medium text-ink-secondary">本次应付</span>
              <span class="text-2xl font-semibold text-ink num-tabular">
                {{ formatCurrency(order.totalAmount) }}
              </span>
            </div>

            <div class="space-y-2.5">
              <AppButton
                variant="primary"
                size="lg"
                block
                :loading="payingOrder"
                :disabled="cancellingOrder || remainingSeconds <= 0"
                @click="payConfirmOpen = true"
              >
                立即支付 {{ formatCurrency(order.totalAmount) }}
              </AppButton>

              <AppButton
                variant="secondary"
                size="md"
                block
                :loading="cancellingOrder"
                :disabled="payingOrder || remainingSeconds <= 0"
                @click="cancelOrderConfirmOpen = true"
              >
                取消未支付订单
              </AppButton>
            </div>

            <p class="text-xs leading-relaxed text-ink-muted">
              当前为模拟体验支付，不会产生真实资金扣款。请在 15 分钟内完成支付，逾期订单将自动关闭并释放所选场地。
            </p>
          </section>

          <!-- Action Card: Paid Cancel / Refund Policy -->
          <section
            v-else-if="order.orderStatus === 'PAID' && paidCancelEligibility.visible"
            class="rounded-card border border-border-subtle bg-surface p-5 space-y-4"
          >
            <div class="flex items-center justify-between gap-2">
              <h3 class="text-sm font-semibold text-ink">
                <template v-if="paidCancelEligibility.status === 'processing'">取消退款处理中</template>
                <template v-else-if="paidCancelEligibility.status === 'eligible'">退改保障政策</template>
                <template v-else>暂不支持线上取消</template>
              </h3>
              <span
                v-if="paidCancelEligibility.status === 'eligible'"
                class="rounded-badge border border-brand-border bg-brand-soft px-2 py-0.5 text-[11px] font-medium text-brand num-tabular"
              >
                全额退 {{ formatCurrency(order.totalAmount) }}
              </span>
            </div>

            <p class="text-xs leading-relaxed text-ink-secondary">
              {{ paidCancelEligibility.reason }}
            </p>

            <AppButton
              v-if="paidCancelEligibility.status === 'eligible'"
              variant="danger-outline"
              size="md"
              block
              :loading="cancellingPaidBooking"
              @click="cancelPaidBookingConfirmOpen = true"
            >
              取消预约并全额退款
            </AppButton>

            <AppButton
              v-else-if="paidCancelEligibility.status === 'processing'"
              variant="secondary"
              size="md"
              block
              loading
              disabled
            >
              取消退款处理中
            </AppButton>
          </section>

          <!-- Action Card: Closed / Refunded Rebook -->
          <section
            v-else-if="order.orderStatus === 'CLOSED' || (isOrderRefunded && booking?.bookingStatus === 'CANCELLED')"
            class="rounded-card border border-border-subtle bg-surface p-5 space-y-3"
          >
            <h3 class="text-sm font-semibold text-ink">重新安排场次</h3>
            <p class="text-xs leading-relaxed text-ink-secondary">
              当前订单已结束。如需重新预订，可直接返回该场馆查看最新实时档期。
            </p>
            <AppButton variant="primary" size="md" block @click="goToVenue">
              重新预约该场馆
            </AppButton>
          </section>

          <!-- Order Reference Metadata Card -->
          <section class="rounded-card border border-border-subtle bg-surface p-5 space-y-3">
            <h3 class="text-xs font-semibold text-ink-muted">订单核对信息</h3>
            <dl class="space-y-3 text-xs">
              <div class="space-y-1">
                <dt class="text-ink-muted">订单编号</dt>
                <dd class="flex items-center justify-between gap-2">
                  <span class="font-mono-code text-ink break-all">{{ order.orderNo }}</span>
                  <button
                    type="button"
                    class="inline-flex shrink-0 items-center gap-1 rounded px-1.5 py-0.5 text-brand hover:bg-brand-soft transition-colors"
                    aria-label="复制订单编号"
                    @click="copyOrderNo"
                  >
                    <Copy class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
                    <span>复制</span>
                  </button>
                </dd>
              </div>
              <div class="flex items-center justify-between gap-3 pt-2 border-t border-border-subtle">
                <dt class="text-ink-muted">下单时间</dt>
                <dd class="text-ink-secondary num-tabular">
                  {{ formatUtcDateTimeInZone(order.createdAt, order.venueZoneId) }}
                </dd>
              </div>
              <div class="flex items-center justify-between gap-3 pt-2 border-t border-border-subtle">
                <dt class="text-ink-muted">营业时区</dt>
                <dd class="font-mono-code text-ink-secondary">{{ order.venueZoneId }}</dd>
              </div>
            </dl>
          </section>
        </aside>
      </div>

      <!-- Controlled Confirmation Modals (Zero ElMessageBox) -->
      <AppConfirmModal
        v-model:open="payConfirmOpen"
        title="确认支付订单"
        :description="`确认支付 ${formatCurrency(order.totalAmount)} 预订「${order.venueNameSnapshot} · ${formatCourtDisplayName(order.sportTypeSnapshot, order.courtCodeSnapshot)}」吗？（当前为模拟支付，不会产生真实扣款）`"
        tone="primary"
        confirm-text="确认支付"
        cancel-text="暂不支付"
        :busy="payingOrder"
        @confirm="executePayOrder"
      />

      <AppConfirmModal
        v-model:open="cancelOrderConfirmOpen"
        title="确认取消未支付订单"
        description="取消后本次订单将立即关闭，并释放您临时锁定的场地时段，供其他用户预约。"
        tone="warning"
        confirm-text="确认取消订单"
        cancel-text="继续保留"
        :busy="cancellingOrder"
        @confirm="executeCancelOrder"
      />

      <AppConfirmModal
        v-model:open="cancelPaidBookingConfirmOpen"
        title="确认取消预约并申请全额退款"
        :description="`确定取消「${order.venueNameSnapshot} · ${formatCourtDisplayName(order.sportTypeSnapshot, order.courtCodeSnapshot)}」的整笔预约吗？`"
        :impact-warning="`取消后将原路全额退回 ${formatCurrency(order.totalAmount)}，并立即释放全部预订时段，此操作不可撤销。`"
        tone="danger"
        confirm-text="确认取消并退款"
        cancel-text="暂不取消"
        :busy="cancellingPaidBooking"
        @confirm="executeCancelPaidBooking"
      />
    </template>
  </div>
</template>

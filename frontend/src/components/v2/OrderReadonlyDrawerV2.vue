<script setup lang="ts">
import { computed, ref } from 'vue';
import { ChevronDown, Copy, RefreshCw } from 'lucide-vue-next';
import AppButton from '@/components/ui/AppButton.vue';
import AppDrawer from '@/components/ui/AppDrawer.vue';
import AppInlineAlert from '@/components/ui/AppInlineAlert.vue';
import AppSkeleton from '@/components/ui/AppSkeleton.vue';
import StatusBadge from '@/components/ui/StatusBadge.vue';
import { useAppToast } from '@/domain/portalTheme';
import {
  ORDER_CLOSE_REASON_TEXT,
  PAYMENT_FAILURE_CODE_LABEL,
  PAYMENT_STATUS_SPEC,
  REFUND_CHANNEL_SPEC_LABEL,
  REFUND_STATUS_SPEC,
  resolveOrderCompositeStatusSpec,
} from '@/domain/statusRegistry';
import { formatUtcDateTimeInZone, formatUtcSlotInVenueZone } from '@/types/booking';
import { formatCourtDisplayName } from '@/types/court';
import type { OrderDetail } from '@/types/order';
import { SPORT_TYPE_LABEL_MAP } from '@/types/venue';
import { formatConsumerPrice } from '@/utils/venueBookingView';

const props = withDefaults(
  defineProps<{
    open: boolean;
    loading: boolean;
    error?: string;
    detail: OrderDetail | null;
    title?: string;
    showUserId?: boolean;
  }>(),
  {
    error: '',
    title: '订单详情（只读）',
    showUserId: false,
  },
);

const emit = defineEmits<{
  (e: 'update:open', value: boolean): void;
  (e: 'retry'): void;
}>();

const toast = useAppToast();
const showTechMeta = ref(false);

const statusSpec = computed(() => {
  if (!props.detail) return null;
  return resolveOrderCompositeStatusSpec(
    props.detail.orderStatus,
    props.detail.closeReason,
    props.detail.refundStatus,
  );
});

const refundSummaryText = computed(() => {
  const d = props.detail;
  if (!d) return '—';
  if (d.refundStatus === 'REFUNDED') {
    return `已全额退款（${formatConsumerPrice(d.refundedAmount ?? d.totalAmount)}）`;
  }
  if (d.refundStatus === 'REFUNDING') return '退款处理中';
  if (d.refundStatus === 'FAILED') return '退款异常（请核查退款记录）';
  return '未退款';
});

async function copyText(label: string, value: string): Promise<void> {
  try {
    await navigator.clipboard.writeText(value);
    toast.success(`已复制${label}`);
  } catch {
    toast.warning('当前浏览器不支持自动复制，请手动选择复制');
  }
}
</script>

<template>
  <AppDrawer
    :open="open"
    :title="title"
    :subtitle="detail ? detail.orderNo : ''"
    size="md"
    @update:open="emit('update:open', $event)"
  >
    <!-- Loading Skeleton -->
    <div v-if="loading" class="space-y-4">
      <div class="flex items-center justify-between">
        <AppSkeleton width="180px" height="22px" />
        <AppSkeleton width="76px" height="22px" />
      </div>
      <AppSkeleton height="120px" rounded="lg" />
      <AppSkeleton height="96px" rounded="lg" />
      <AppSkeleton height="84px" rounded="lg" />
    </div>

    <!-- Error + Retry -->
    <AppInlineAlert v-else-if="error" tone="danger" title="加载订单详情失败" :description="error">
      <template #actions>
        <AppButton size="sm" variant="secondary" @click="emit('retry')">
          <template #icon><RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" /></template>
          重试
        </AppButton>
      </template>
    </AppInlineAlert>

    <!-- Loaded Detail -->
    <div v-else-if="detail" class="space-y-5 text-[13px]">
      <!-- Header Summary -->
      <div class="rounded-card border border-border-subtle bg-surface-subtle p-4 space-y-3">
        <div class="flex items-start justify-between gap-3">
          <div class="min-w-0">
            <div class="text-[15px] font-semibold text-ink leading-snug">
              {{ detail.venueNameSnapshot }}
            </div>
            <div class="mt-0.5 text-xs text-ink-secondary">
              {{ SPORT_TYPE_LABEL_MAP[detail.sportTypeSnapshot] ?? detail.sportTypeSnapshot }}
              <span class="mx-1 text-border-strong">/</span>
              {{ formatCourtDisplayName(detail.sportTypeSnapshot, detail.courtCodeSnapshot) }}
            </div>
          </div>
          <StatusBadge
            v-if="statusSpec"
            :label="statusSpec.label"
            :tone="statusSpec.tone"
            :show-dot="statusSpec.showDot"
          />
        </div>

        <div class="flex items-baseline justify-between border-t border-border-subtle pt-3">
          <span class="text-xs text-ink-muted">订单总额（{{ detail.slotCount }} 小时）</span>
          <span class="text-xl font-semibold text-ink num-tabular">
            {{ formatConsumerPrice(detail.totalAmount) }}
          </span>
        </div>
      </div>

      <!-- Key Fields Grid -->
      <dl class="grid grid-cols-2 gap-x-4 gap-y-3 rounded-card border border-border-subtle bg-surface p-4">
        <div>
          <dt class="text-xs text-ink-muted">下单用户</dt>
          <dd class="mt-0.5 font-medium text-ink">
            {{ detail.userNickname || (showUserId ? `用户 ${detail.userId}` : '运动会员') }}
            <span v-if="showUserId" class="ml-1 text-xs text-ink-muted font-mono-code">
              ({{ detail.userId }})
            </span>
          </dd>
        </div>
        <div>
          <dt class="text-xs text-ink-muted">预约日期</dt>
          <dd class="mt-0.5 font-medium text-ink num-tabular">{{ detail.businessDate }}</dd>
        </div>
        <div>
          <dt class="text-xs text-ink-muted">创建时间</dt>
          <dd class="mt-0.5 text-ink-secondary num-tabular">
            {{ formatUtcDateTimeInZone(detail.createdAt, detail.venueZoneId) }}
          </dd>
        </div>
        <div>
          <dt class="text-xs text-ink-muted">支付截止</dt>
          <dd class="mt-0.5 text-ink-secondary num-tabular">
            {{ formatUtcDateTimeInZone(detail.paymentDeadline, detail.venueZoneId) }}
          </dd>
        </div>
        <div>
          <dt class="text-xs text-ink-muted">支付时间</dt>
          <dd class="mt-0.5 text-ink-secondary num-tabular">
            {{ formatUtcDateTimeInZone(detail.paidAt, detail.venueZoneId) }}
          </dd>
        </div>
        <div>
          <dt class="text-xs text-ink-muted">关闭原因 / 时间</dt>
          <dd class="mt-0.5 text-ink-secondary num-tabular">
            {{ detail.closeReason ? ORDER_CLOSE_REASON_TEXT[detail.closeReason] : '—' }}
            <span v-if="detail.closedAt" class="block text-[11px] text-ink-muted">
              {{ formatUtcDateTimeInZone(detail.closedAt, detail.venueZoneId) }}
            </span>
          </dd>
        </div>
        <div class="col-span-2 border-t border-border-subtle pt-2.5">
          <dt class="text-xs text-ink-muted">退款状态</dt>
          <dd class="mt-0.5 font-medium num-tabular" :class="detail.refundStatus === 'FAILED' ? 'text-status-danger-text' : 'text-ink'">
            {{ refundSummaryText }}
            <span v-if="detail.refundedAt" class="ml-2 text-xs font-normal text-ink-muted">
              {{ formatUtcDateTimeInZone(detail.refundedAt, detail.venueZoneId) }}
            </span>
          </dd>
        </div>
      </dl>

      <!-- Price Snapshots -->
      <section class="space-y-2">
        <h3 class="text-xs font-semibold text-ink">
          时段价格快照（{{ detail.priceSnapshots.length }} 个时段）
        </h3>
        <div class="rounded-card border border-border-subtle bg-surface overflow-hidden">
          <table class="w-full text-left border-collapse">
            <thead>
              <tr class="border-b border-border-subtle bg-surface-subtle text-[11px] font-medium text-ink-muted">
                <th class="px-3 py-2">预约时段（{{ detail.venueZoneId }}）</th>
                <th class="px-3 py-2 text-right">单价</th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="snap in detail.priceSnapshots"
                :key="snap.snapshotId"
                class="border-b border-border-subtle last:border-b-0"
              >
                <td class="px-3 py-2 font-medium text-ink num-tabular">
                  {{ formatUtcSlotInVenueZone(snap.slotStartAtUtc, snap.slotEndAtUtc, detail.venueZoneId) }}
                </td>
                <td class="px-3 py-2 text-right font-medium text-ink num-tabular">
                  {{ formatConsumerPrice(snap.unitAmount) }}
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <!-- Payments Timeline -->
      <section class="space-y-2">
        <h3 class="text-xs font-semibold text-ink">支付记录（{{ detail.payments.length }} 条）</h3>
        <div
          v-if="detail.payments.length === 0"
          class="rounded-card border border-border-subtle bg-surface-subtle px-3.5 py-3 text-xs text-ink-muted"
        >
          暂无支付尝试记录
        </div>
        <div v-else class="space-y-2">
          <div
            v-for="pay in detail.payments"
            :key="pay.paymentId"
            class="flex items-start justify-between gap-3 rounded-card border border-border-subtle bg-surface px-3.5 py-2.5"
          >
            <div class="space-y-1 min-w-0">
              <div class="flex items-center gap-2">
                <StatusBadge
                  compact
                  :label="PAYMENT_STATUS_SPEC[pay.paymentStatus]?.label ?? pay.paymentStatus"
                  :tone="PAYMENT_STATUS_SPEC[pay.paymentStatus]?.tone ?? 'neutral'"
                />
                <span class="text-xs text-ink-muted num-tabular">
                  {{ formatUtcDateTimeInZone(pay.completedAt || pay.requestedAt, detail.venueZoneId) }}
                </span>
              </div>
              <div v-if="pay.failureCode" class="text-xs text-status-danger-text">
                {{ PAYMENT_FAILURE_CODE_LABEL[pay.failureCode] ?? pay.failureCode }}
              </div>
            </div>
            <span class="font-semibold text-ink num-tabular shrink-0">
              {{ formatConsumerPrice(pay.amount) }}
            </span>
          </div>
        </div>
      </section>

      <!-- Refunds Timeline -->
      <section v-if="(detail.refunds?.length ?? 0) > 0" class="space-y-2">
        <h3 class="text-xs font-semibold text-ink">退款记录（{{ detail.refunds?.length ?? 0 }} 条）</h3>
        <div class="space-y-2">
          <div
            v-for="refItem in detail.refunds"
            :key="refItem.refundId"
            class="rounded-card border border-border-subtle bg-surface px-3.5 py-2.5 space-y-1.5"
          >
            <div class="flex items-center justify-between gap-2">
              <div class="flex items-center gap-2 min-w-0">
                <StatusBadge
                  compact
                  :label="REFUND_STATUS_SPEC[refItem.refundStatus]?.label ?? refItem.refundStatus"
                  :tone="REFUND_STATUS_SPEC[refItem.refundStatus]?.tone ?? 'neutral'"
                />
                <span class="text-xs text-ink-secondary truncate">
                  {{ REFUND_CHANNEL_SPEC_LABEL[refItem.refundChannel] ?? refItem.refundChannel }}
                </span>
              </div>
              <span class="font-semibold text-ink num-tabular shrink-0">
                {{ formatConsumerPrice(refItem.amount) }}
              </span>
            </div>
            <div class="flex flex-wrap items-center justify-between gap-2 text-xs text-ink-muted">
              <span class="font-mono-code break-all">{{ refItem.refundNo }}</span>
              <span class="num-tabular">
                {{ formatUtcDateTimeInZone(refItem.completedAt || refItem.requestedAt, detail.venueZoneId) }}
              </span>
            </div>
            <div v-if="refItem.reason || refItem.failureCode" class="text-xs text-ink-secondary">
              {{ refItem.failureCode || refItem.reason }}
            </div>
          </div>
        </div>
      </section>

      <!-- Collapsible Technical Metadata (strictly respects showUserId) -->
      <div class="rounded-card border border-border-subtle bg-surface">
        <button
          type="button"
          class="flex w-full items-center justify-between px-3.5 py-2.5 text-xs font-medium text-ink-secondary hover:bg-surface-hover"
          :aria-expanded="showTechMeta"
          @click="showTechMeta = !showTechMeta"
        >
          <span>技术与归属标识</span>
          <ChevronDown
            class="h-4 w-4 transition-transform duration-150"
            :class="showTechMeta ? 'rotate-180' : ''"
            :stroke-width="1.5"
            aria-hidden="true"
          />
        </button>
        <div
          v-if="showTechMeta"
          class="border-t border-border-subtle px-3.5 py-3 space-y-2 text-xs"
        >
          <div class="flex items-center justify-between gap-2">
            <span class="text-ink-muted">订单编号</span>
            <button
              type="button"
              class="inline-flex items-center gap-1 font-mono-code text-ink hover:text-brand"
              @click="copyText('订单编号', detail.orderNo)"
            >
              <span>{{ detail.orderNo }}</span>
              <Copy class="h-3 w-3" :stroke-width="1.5" aria-hidden="true" />
            </button>
          </div>
          <div class="flex items-center justify-between gap-2">
            <span class="text-ink-muted">订单 ID / 预约 ID</span>
            <span class="font-mono-code text-ink-secondary">{{ detail.orderId }} / {{ detail.bookingId }}</span>
          </div>
          <div v-if="showUserId" class="flex items-center justify-between gap-2">
            <span class="text-ink-muted">下单用户 ID</span>
            <span class="font-mono-code text-ink-secondary">{{ detail.userId }}</span>
          </div>
          <div class="flex items-center justify-between gap-2">
            <span class="text-ink-muted">归属商家 / 场馆 / 场地</span>
            <span class="font-mono-code text-ink-secondary">
              {{ detail.merchantIdSnapshot }} / {{ detail.venueId }} / {{ detail.courtId }}
            </span>
          </div>
        </div>
      </div>
    </div>
  </AppDrawer>
</template>

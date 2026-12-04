import type { SportType } from '@/types/venue';

export type OrderStatus = 'PENDING_PAYMENT' | 'PAID' | 'CLOSED';

export type OrderRefundStatus = 'NONE' | 'REFUNDING' | 'REFUNDED' | 'FAILED';

export type RefundStatus = 'SUCCEEDED' | 'FAILED';

export type OrderCloseReason = 'USER_CANCEL' | 'TIMEOUT';

export type PaymentStatus = 'SUCCEEDED' | 'REJECTED' | 'LATE';

export const ORDER_STATUS_META: Record<
  OrderStatus,
  { label: string; type: 'primary' | 'success' | 'info' }
> = {
  PENDING_PAYMENT: { label: '待支付', type: 'primary' },
  PAID: { label: '支付成功', type: 'success' },
  CLOSED: { label: '已关闭', type: 'info' },
};

export const ORDER_CLOSE_REASON_LABEL: Record<OrderCloseReason, string> = {
  USER_CANCEL: '已取消',
  TIMEOUT: '已超时关闭',
};

export const PAYMENT_STATUS_META: Record<
  PaymentStatus,
  { label: string; type: 'success' | 'danger' | 'warning' }
> = {
  SUCCEEDED: { label: '支付成功', type: 'success' },
  REJECTED: { label: '未支付成功', type: 'danger' },
  LATE: { label: '超时未完成支付', type: 'warning' },
};

export const REFUND_STATUS_META: Record<
  RefundStatus,
  { label: string; type: 'success' | 'danger' }
> = {
  SUCCEEDED: { label: '退款成功', type: 'success' },
  FAILED: { label: '退款失败', type: 'danger' },
};

export const REFUND_CHANNEL_LABEL: Record<string, string> = {
  ORIGINAL_SIMULATED: '原支付渠道全额退回',
};

export function getOrderBusinessStatusMeta(
  orderStatus: OrderStatus,
  closeReason?: OrderCloseReason | null,
  refundStatus?: OrderRefundStatus | null,
): { label: string; type: 'warning' | 'success' | 'info' } {
  if (orderStatus === 'PENDING_PAYMENT') {
    return { label: '待支付', type: 'warning' };
  }
  if (orderStatus === 'PAID') {
    if (refundStatus === 'REFUNDED') {
      return { label: '已全额退款', type: 'info' };
    }
    if (refundStatus === 'REFUNDING') {
      return { label: '退款处理中', type: 'warning' };
    }
    return { label: '支付成功', type: 'success' };
  }
  if (closeReason === 'TIMEOUT') {
    return { label: '已过期', type: 'info' };
  }
  if (closeReason === 'USER_CANCEL') {
    return { label: '已取消', type: 'info' };
  }
  return { label: '已关闭', type: 'info' };
}

export interface OrderPriceSnapshotItem {
  snapshotId: string;
  bookingSlotId: string;
  courtId: string;
  slotStartAtUtc: string;
  slotEndAtUtc: string;
  unitAmount: number;
}

export interface PaymentRecordItem {
  paymentId: string;
  paymentRequestKey: string;
  amount: number;
  paymentStatus: PaymentStatus;
  requestedAt: string;
  completedAt?: string | null;
  failureCode?: string | null;
}

export interface RefundRecordItem {
  refundId: string;
  refundNo: string;
  paymentId: string;
  refundRequestKey: string;
  refundChannel: string;
  amount: number;
  refundStatus: RefundStatus;
  reason?: string | null;
  requestedAt: string;
  completedAt?: string | null;
  failureCode?: string | null;
}

export interface OrderSummary {
  orderId: string;
  orderNo: string;
  bookingId: string;
  userId: string;
  userNickname?: string | null;
  venueId: string;
  courtId: string;
  merchantIdSnapshot: string;
  venueNameSnapshot: string;
  courtCodeSnapshot: string;
  sportTypeSnapshot: SportType;
  businessDate: string;
  venueZoneId: string;
  slotCount: number;
  paymentDeadline: string;
  totalAmount: number;
  orderStatus: OrderStatus;
  refundStatus?: OrderRefundStatus;
  refundedAmount?: number;
  closeReason?: OrderCloseReason | null;
  paidAt?: string | null;
  refundedAt?: string | null;
  closedAt?: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface OrderDetail extends OrderSummary {
  priceSnapshots: OrderPriceSnapshotItem[];
  payments: PaymentRecordItem[];
  refunds?: RefundRecordItem[];
}

export interface PayOrderRequest {
  amount: number;
}

export interface OrderPayResult {
  orderId: string;
  orderNo: string;
  bookingId: string;
  orderStatus: OrderStatus;
  totalAmount: number;
  paidAt: string;
  payment: PaymentRecordItem;
}

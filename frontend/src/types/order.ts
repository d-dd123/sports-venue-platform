import type { SportType } from '@/types/venue';

export type OrderStatus = 'PENDING_PAYMENT' | 'PAID' | 'CLOSED';

export type OrderCloseReason = 'USER_CANCEL' | 'TIMEOUT';

export type PaymentStatus = 'SUCCEEDED' | 'REJECTED' | 'LATE';

export const ORDER_STATUS_META: Record<
  OrderStatus,
  { label: string; type: 'primary' | 'success' | 'info' }
> = {
  PENDING_PAYMENT: { label: '待支付', type: 'primary' },
  PAID: { label: '已支付', type: 'success' },
  CLOSED: { label: '已关闭', type: 'info' },
};

export const ORDER_CLOSE_REASON_LABEL: Record<OrderCloseReason, string> = {
  USER_CANCEL: '用户主动取消',
  TIMEOUT: '15 分钟未支付自动超时关闭',
};

export const PAYMENT_STATUS_META: Record<
  PaymentStatus,
  { label: string; type: 'success' | 'danger' | 'warning' }
> = {
  SUCCEEDED: { label: '支付成功', type: 'success' },
  REJECTED: { label: '支付被拒绝', type: 'danger' },
  LATE: { label: '超时迟到支付', type: 'warning' },
};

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

export interface OrderSummary {
  orderId: string;
  orderNo: string;
  bookingId: string;
  userId: string;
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
  closeReason?: OrderCloseReason | null;
  paidAt?: string | null;
  closedAt?: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface OrderDetail extends OrderSummary {
  priceSnapshots: OrderPriceSnapshotItem[];
  payments: PaymentRecordItem[];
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

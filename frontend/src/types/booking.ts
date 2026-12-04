import type { SportType } from '@/types/venue';

export type BookingStatus =
  | 'CREATING'
  | 'ORDER_PENDING'
  | 'PENDING_PAYMENT'
  | 'CONFIRMING'
  | 'CONFIRMED'
  | 'CANCEL_PENDING'
  | 'RELEASING'
  | 'CANCELLED'
  | 'EXPIRED'
  | 'CREATE_FAILED';

export const BOOKING_STATUS_META: Record<
  BookingStatus,
  { label: string; type: 'success' | 'warning' | 'danger' | 'info' | 'primary' }
> = {
  CREATING: { label: '订单生成中', type: 'warning' },
  ORDER_PENDING: { label: '订单生成中', type: 'warning' },
  PENDING_PAYMENT: { label: '待支付', type: 'primary' },
  CONFIRMING: { label: '预约确认中', type: 'warning' },
  CONFIRMED: { label: '预约已确认', type: 'success' },
  CANCEL_PENDING: { label: '取消处理中', type: 'warning' },
  RELEASING: { label: '取消处理中', type: 'info' },
  CANCELLED: { label: '预约已取消', type: 'info' },
  EXPIRED: { label: '预约已过期', type: 'info' },
  CREATE_FAILED: { label: '预约未成功', type: 'danger' },
};

export interface CreateBookingRequest {
  venueId: string;
  courtId: string;
  businessDate: string;
  slotStartAtUtcList: string[];
  expectedTotalAmount: number;
}

export interface BookingSlotItem {
  bookingSlotId: string;
  courtId: string;
  slotStartAtUtc: string;
  slotEndAtUtc: string;
  unitAmount: number;
}

export interface BookingSummary {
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
  quotedTotalAmount: number;
  holdExpiresAt: string;
  cancelDeadlineAt?: string | null;
  orderId?: string | null;
  bookingStatus: BookingStatus;
  createdAt: string;
  updatedAt: string;
}

export interface BookingDetail extends BookingSummary {
  slots: BookingSlotItem[];
}

export interface BookingCreateResult {
  bookingId: string;
  bookingStatus: BookingStatus;
  orderId?: string | null;
  orderNo?: string | null;
  paymentDeadline?: string | null;
  venueId: string;
  courtId: string;
  venueNameSnapshot: string;
  courtCodeSnapshot: string;
  sportTypeSnapshot: SportType;
  businessDate: string;
  venueZoneId: string;
  slotCount: number;
  quotedTotalAmount: number;
  holdExpiresAt: string;
  slots: BookingSlotItem[];
}

export interface BookingCreateOutcome {
  pendingOrder: boolean;
  result: BookingCreateResult;
  message: string;
}

export interface BookingCancelResult {
  bookingId: string;
  orderId?: string | null;
  bookingStatus: BookingStatus;
  refundStatus: string;
  refundId?: string | null;
  refundNo?: string | null;
  refundAmount?: number | null;
  refundedAt?: string | null;
  cancelDeadlineAt?: string | null;
}

export interface BookingCancelOutcome {
  pendingConvergence: boolean;
  result: BookingCancelResult;
  message: string;
}

export function formatUtcTimeInZone(utcIso: string, zoneId = 'Asia/Shanghai'): string {
  const date = new Date(utcIso);
  if (Number.isNaN(date.getTime())) {
    return utcIso;
  }
  try {
    return new Intl.DateTimeFormat('zh-CN', {
      timeZone: zoneId || 'Asia/Shanghai',
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    }).format(date);
  } catch {
    return utcIso;
  }
}

export function formatUtcSlotInVenueZone(
  slotStartAtUtc: string,
  slotEndAtUtc: string,
  zoneId = 'Asia/Shanghai',
): string {
  return `${formatUtcTimeInZone(slotStartAtUtc, zoneId)} - ${formatUtcTimeInZone(slotEndAtUtc, zoneId)}`;
}

export function formatUtcDateTimeInZone(utcIso?: string | null, zoneId = 'Asia/Shanghai'): string {
  if (!utcIso) {
    return '-';
  }
  const date = new Date(utcIso);
  if (Number.isNaN(date.getTime())) {
    return utcIso;
  }
  try {
    return new Intl.DateTimeFormat('zh-CN', {
      timeZone: zoneId || 'Asia/Shanghai',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      second: '2-digit',
      hourCycle: 'h23',
    }).format(date);
  } catch {
    return utcIso;
  }
}

import type { AccountStatus, RoleCode } from '@/types/auth';
import type { AppealStatus, AppealTargetType } from '@/types/appeal';
import type { SlotAvailabilityStatus, SlotUnavailableReason } from '@/types/availability';
import type { BookingStatus } from '@/types/booking';
import type { CourtStatus } from '@/types/court';
import type { MerchantStatus } from '@/types/merchant';
import type {
  OrderCloseReason,
  OrderRefundStatus,
  OrderStatus,
  PaymentStatus,
  RefundStatus,
} from '@/types/order';
import type { VenueReviewStatus, VenueStatus } from '@/types/venue';

export type SemanticTone = 'success' | 'warning' | 'danger' | 'info' | 'neutral';

export interface StatusDisplaySpec {
  label: string;
  tone: SemanticTone;
  showDot: boolean;
}

export const ACCOUNT_STATUS_SPEC: Record<AccountStatus, StatusDisplaySpec> = {
  ACTIVE: { label: '正常', tone: 'success', showDot: true },
  DISABLED: { label: '已停用', tone: 'danger', showDot: true },
};

export const ROLE_CODE_SPEC: Record<RoleCode, StatusDisplaySpec> = {
  USER: { label: '普通用户', tone: 'neutral', showDot: false },
  MERCHANT: { label: '场馆商家', tone: 'info', showDot: false },
  PLATFORM_ADMIN: { label: '平台管理员', tone: 'warning', showDot: false },
};

export const MERCHANT_STATUS_SPEC: Record<MerchantStatus, StatusDisplaySpec> = {
  PENDING: { label: '入驻待审核', tone: 'warning', showDot: true },
  ACTIVE: { label: '正常合作', tone: 'success', showDot: true },
  REJECTED: { label: '入驻已驳回', tone: 'danger', showDot: true },
  DISABLED: { label: '已停用（只读）', tone: 'danger', showDot: true },
};

export const VENUE_REVIEW_STATUS_SPEC: Record<VenueReviewStatus, StatusDisplaySpec> = {
  PENDING: { label: '审核中', tone: 'warning', showDot: true },
  APPROVED: { label: '已通过', tone: 'success', showDot: true },
  REJECTED: { label: '已驳回', tone: 'danger', showDot: true },
};

export const VENUE_STATUS_SPEC: Record<VenueStatus, StatusDisplaySpec> = {
  OPEN: { label: '营业中', tone: 'success', showDot: true },
  PAUSED: { label: '暂停营业', tone: 'warning', showDot: true },
  OFFLINE: { label: '未上架', tone: 'neutral', showDot: true },
  FORCED_OFFLINE: { label: '平台强制下架', tone: 'danger', showDot: true },
};

export const COURT_STATUS_SPEC: Record<CourtStatus, StatusDisplaySpec> = {
  ACTIVE: { label: '启用中', tone: 'success', showDot: true },
  DISABLED: { label: '已停用', tone: 'neutral', showDot: true },
};

export const APPEAL_TARGET_TYPE_LABEL: Record<AppealTargetType, string> = {
  MERCHANT: '商家主体',
  VENUE: '场馆整改',
};

export const APPEAL_STATUS_SPEC: Record<AppealStatus, StatusDisplaySpec> = {
  PENDING: { label: '待审核', tone: 'warning', showDot: true },
  APPROVED: { label: '申诉已通过', tone: 'success', showDot: true },
  REJECTED: { label: '申诉已驳回', tone: 'danger', showDot: true },
  CLOSED: { label: '已自动关闭', tone: 'neutral', showDot: true },
};

export const BOOKING_STATUS_SPEC: Record<BookingStatus, StatusDisplaySpec> = {
  CREATING: { label: '创建中', tone: 'info', showDot: true },
  ORDER_PENDING: { label: '订单确认中', tone: 'info', showDot: true },
  PENDING_PAYMENT: { label: '待支付', tone: 'warning', showDot: true },
  CONFIRMING: { label: '场地确认中', tone: 'info', showDot: true },
  CONFIRMED: { label: '已确认', tone: 'success', showDot: true },
  CANCEL_PENDING: { label: '取消退款中', tone: 'warning', showDot: true },
  RELEASING: { label: '占片释放中', tone: 'neutral', showDot: true },
  CANCELLED: { label: '已取消', tone: 'neutral', showDot: true },
  EXPIRED: { label: '已过期', tone: 'neutral', showDot: true },
  CREATE_FAILED: { label: '创建失败', tone: 'danger', showDot: true },
};

export const PAYMENT_STATUS_SPEC: Record<PaymentStatus, StatusDisplaySpec> = {
  SUCCEEDED: { label: '支付成功', tone: 'success', showDot: true },
  REJECTED: { label: '支付被拒', tone: 'danger', showDot: true },
  LATE: { label: '逾期支付（已拒）', tone: 'danger', showDot: true },
};

export const PAYMENT_FAILURE_CODE_LABEL: Record<string, string> = {
  ORDER_ALREADY_PAID: '订单已完成支付',
  ORDER_TIMEOUT_CLOSED: '订单已超时关闭',
  ORDER_CLOSED: '订单已取消关闭',
  ORDER_PAYMENT_EXPIRED: '超过 15 分钟支付截止时间',
  PAYMENT_AMOUNT_MISMATCH: '支付金额与订单总额不一致',
};

export const REFUND_STATUS_SPEC: Record<RefundStatus, StatusDisplaySpec> = {
  SUCCEEDED: { label: '退款成功', tone: 'success', showDot: true },
  FAILED: { label: '退款失败', tone: 'danger', showDot: true },
};

export const REFUND_CHANNEL_SPEC_LABEL: Record<string, string> = {
  ORIGINAL_SIMULATED: '原路退回（模拟渠道）',
};

export const ORDER_CLOSE_REASON_TEXT: Record<OrderCloseReason, string> = {
  USER_CANCEL: '用户主动取消',
  TIMEOUT: '超时未支付自动关闭',
};

export const SLOT_UNAVAILABLE_SHORT_LABEL: Record<SlotUnavailableReason, string> = {
  VENUE_PAUSED: '暂停',
  PAST_SLOT: '已过',
  NO_PRICE: '未定价',
};

export function resolveOrderCompositeStatusSpec(
  orderStatus: OrderStatus,
  closeReason?: OrderCloseReason | null,
  refundStatus?: OrderRefundStatus | null,
): StatusDisplaySpec {
  if (orderStatus === 'PAID') {
    if (refundStatus === 'REFUNDED') {
      return { label: '已全额退款', tone: 'neutral', showDot: true };
    }
    if (refundStatus === 'REFUNDING') {
      return { label: '退款处理中', tone: 'warning', showDot: true };
    }
    if (refundStatus === 'FAILED') {
      return { label: '退款异常', tone: 'danger', showDot: true };
    }
    return { label: '已支付', tone: 'success', showDot: true };
  }
  if (orderStatus === 'CLOSED') {
    if (closeReason === 'TIMEOUT') {
      return { label: '超时关闭', tone: 'neutral', showDot: true };
    }
    return { label: '已取消', tone: 'neutral', showDot: true };
  }
  return { label: '待支付', tone: 'warning', showDot: true };
}

export function resolveSlotCellMeta(
  status: SlotAvailabilityStatus,
  reason: SlotUnavailableReason | null,
): { shortLabel: string; description: string } {
  if (status === 'AVAILABLE') {
    return { shortLabel: '可约', description: '当前时段可预约' };
  }
  if (status === 'BOOKED') {
    return { shortLabel: '已订', description: '已被其他用户预约' };
  }
  if (reason === 'VENUE_PAUSED') {
    return { shortLabel: '暂停', description: '场馆暂停营业' };
  }
  if (reason === 'PAST_SLOT') {
    return { shortLabel: '已过', description: '时段已过预约截止' };
  }
  if (reason === 'NO_PRICE') {
    return { shortLabel: '未定价', description: '商家尚未配置该时段价格' };
  }
  return { shortLabel: '不可约', description: '当前时段暂不可约' };
}

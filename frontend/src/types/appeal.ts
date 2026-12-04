export type AppealTargetType = 'MERCHANT' | 'VENUE';

export type AppealStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CLOSED';

export type AppealReviewDecision = 'APPROVE' | 'REJECT';

export interface GovernanceAppealSummary {
  appealId: string;
  targetType: AppealTargetType;
  targetId: string;
  targetName: string;
  merchantId: string;
  merchantName: string;
  venueId?: string | null;
  venueName?: string | null;
  submittedByUserId: string;
  appealStatus: AppealStatus;
  reasonSnapshot?: string | null;
  appealContent: string;
  contactName?: string | null;
  contactPhone?: string | null;
  reviewedByUserId?: string | null;
  reviewReason?: string | null;
  reviewedAt?: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface GovernanceAppealCreateRequest {
  targetType: AppealTargetType;
  venueId?: string | null;
  appealContent: string;
  contactName?: string | null;
  contactPhone?: string | null;
}

export interface GovernanceAppealReviewRequest {
  decision: AppealReviewDecision;
  reason: string;
}

export function getAppealTargetTypeLabel(targetType?: AppealTargetType | string | null): string {
  if (targetType === 'MERCHANT') {
    return '商家主体停用申诉';
  }
  if (targetType === 'VENUE') {
    return '场馆强制下架申诉';
  }
  return '治理申诉';
}

export function getAppealStatusLabel(status?: AppealStatus | string | null): string {
  switch (status) {
    case 'PENDING':
      return '待审核';
    case 'APPROVED':
      return '已通过';
    case 'REJECTED':
      return '已驳回';
    case 'CLOSED':
      return '已自动关闭';
    default:
      return status || '未知状态';
  }
}

export function getAppealStatusTagType(
  status?: AppealStatus | string | null,
): 'warning' | 'success' | 'danger' | 'info' {
  switch (status) {
    case 'PENDING':
      return 'warning';
    case 'APPROVED':
      return 'success';
    case 'REJECTED':
      return 'danger';
    default:
      return 'info';
  }
}

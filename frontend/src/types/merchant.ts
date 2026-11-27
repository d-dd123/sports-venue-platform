export type MerchantStatus = 'PENDING' | 'ACTIVE' | 'REJECTED' | 'DISABLED';

export type MerchantReviewDecision = 'APPROVE' | 'REJECT';

export interface MerchantApplication {
  merchantId: string;
  applicantUserId: string;
  businessName: string;
  contactName: string;
  contactPhone: string;
  merchantStatus: MerchantStatus;
  reviewReason?: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface MerchantApplicationRequest {
  businessName: string;
  contactName: string;
  contactPhone: string;
}

export interface MerchantReviewRequest {
  decision: MerchantReviewDecision;
  reason: string;
}

export interface MerchantStatusUpdateRequest {
  merchantStatus: 'ACTIVE' | 'DISABLED';
  reason: string;
}

export interface PageResult<T> {
  items: T[];
  page: number;
  pageSize: number;
  total: number;
}

export type SportType =
  | 'BADMINTON'
  | 'BASKETBALL'
  | 'FOOTBALL'
  | 'TENNIS'
  | 'TABLE_TENNIS'
  | 'SWIMMING'
  | 'FITNESS'
  | 'OTHER';

export const SPORT_TYPE_OPTIONS: Array<{ value: SportType; label: string }> = [
  { value: 'BADMINTON', label: '羽毛球' },
  { value: 'BASKETBALL', label: '篮球' },
  { value: 'FOOTBALL', label: '足球' },
  { value: 'TENNIS', label: '网球' },
  { value: 'TABLE_TENNIS', label: '乒乓球' },
  { value: 'SWIMMING', label: '游泳' },
  { value: 'FITNESS', label: '健身' },
  { value: 'OTHER', label: '其他' },
];

export const SPORT_TYPE_LABEL_MAP: Record<SportType, string> = {
  BADMINTON: '羽毛球',
  BASKETBALL: '篮球',
  FOOTBALL: '足球',
  TENNIS: '网球',
  TABLE_TENNIS: '乒乓球',
  SWIMMING: '游泳',
  FITNESS: '健身',
  OTHER: '其他',
};

export type VenueReviewStatus = 'PENDING' | 'APPROVED' | 'REJECTED';

export type VenueStatus = 'OFFLINE' | 'OPEN' | 'PAUSED' | 'FORCED_OFFLINE';

export type MerchantVenueTargetStatus = 'OFFLINE' | 'OPEN' | 'PAUSED';

export type VenueReviewDecision = 'APPROVE' | 'REJECT';

export interface VenueSummary {
  venueId: string;
  merchantId: string;
  merchantName: string;
  venueName: string;
  sportTypes: SportType[];
  coverUrl?: string | null;
  description: string;
  contactPhone: string;
  province: string;
  city: string;
  district: string;
  address: string;
  zoneId: string;
  reviewStatus: VenueReviewStatus;
  venueStatus: VenueStatus;
  statusReason?: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface VenueUpsertRequest {
  venueName: string;
  sportTypes: SportType[];
  description?: string;
  contactPhone: string;
  province: string;
  city: string;
  district?: string;
  address: string;
  zoneId?: string;
}

export interface VenueStatusUpdateRequest {
  venueStatus: MerchantVenueTargetStatus;
}

export interface VenueReviewRequest {
  decision: VenueReviewDecision;
  reason: string;
}

export interface VenueForceOfflineRequest {
  reason: string;
}

export interface VenueRestoreRequest {
  reason: string;
}

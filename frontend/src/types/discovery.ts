import type { CourtSummary } from '@/types/court';
import type { PriceRuleItem } from '@/types/pricing';
import type { ScheduleRuleItem, SpecialDateRuleItem } from '@/types/schedule';
import type { SportType, VenueSummary } from '@/types/venue';

export interface PublicVenueQueryParams {
  page?: number;
  pageSize?: number;
  sportType?: SportType | '';
  city?: string;
  district?: string;
  keyword?: string;
}

export interface PublicVenueDetail {
  venue: VenueSummary;
  courts: CourtSummary[];
  schedules: ScheduleRuleItem[];
  specialDates: SpecialDateRuleItem[];
  priceRules: PriceRuleItem[];
}

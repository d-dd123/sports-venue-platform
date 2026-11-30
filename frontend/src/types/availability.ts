import type { SportType, VenueStatus } from '@/types/venue';

export type SlotAvailabilityStatus = 'AVAILABLE' | 'BOOKED' | 'UNAVAILABLE';

export type SlotUnavailableReason = 'VENUE_PAUSED' | 'PAST_SLOT' | 'NO_PRICE';

export interface AvailabilitySlotItem {
  startTime: string;
  endTime: string;
  slotStartAtUtc: string;
  slotEndAtUtc: string;
  unitAmount: number | null;
  status: SlotAvailabilityStatus;
  unavailableReason: SlotUnavailableReason | null;
}

export interface CourtAvailabilityItem {
  courtId: string;
  courtCode: string;
  sportType: SportType;
  slots: AvailabilitySlotItem[];
}

export interface VenueAvailabilityResponse {
  venueId: string;
  venueName: string;
  venueStatus: VenueStatus;
  zoneId: string;
  businessDate: string;
  isOpen: boolean;
  openTime: string | null;
  closeTime: string | null;
  isSpecialDate: boolean;
  scheduleRemark: string;
  courts: CourtAvailabilityItem[];
}

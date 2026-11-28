import { SPORT_TYPE_LABEL_MAP, type SportType } from '@/types/venue';

export type CourtStatus = 'ACTIVE' | 'DISABLED';

export interface CourtSummary {
  courtId: string;
  venueId: string;
  courtCode: string;
  sportType: SportType;
  courtStatus: CourtStatus;
  createdAt: string;
  updatedAt: string;
}

export interface CourtCreateRequest {
  sportType: SportType;
}

export interface CourtUpdateRequest {
  sportType: SportType;
  courtCode?: string;
}

export interface CourtStatusUpdateRequest {
  courtStatus: CourtStatus;
}

export function formatCourtDisplayName(sportType: SportType, courtCode: string): string {
  const sportLabel = SPORT_TYPE_LABEL_MAP[sportType] ?? sportType;
  const trimmed = courtCode.trim();
  if (/^\d+$/.test(trimmed)) {
    return `${sportLabel} ${trimmed}号场`;
  }
  return `${sportLabel} ${trimmed}`;
}

export function predictNextCourtCode(courts: CourtSummary[], sportType: SportType): string {
  let maxNumber = 0;
  for (const court of courts) {
    if (court.sportType !== sportType) {
      continue;
    }
    const trimmed = court.courtCode.trim();
    if (/^\d+$/.test(trimmed)) {
      const parsed = Number.parseInt(trimmed, 10);
      if (Number.isFinite(parsed) && parsed > maxNumber) {
        maxNumber = parsed;
      }
    }
  }
  return String(maxNumber + 1).padStart(2, '0');
}

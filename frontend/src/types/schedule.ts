export interface ScheduleItemInput {
  weekday: number;
  isOpen: boolean;
  openTime?: string | null;
  closeTime?: string | null;
}

export interface WeeklySchedulePutRequest {
  items: ScheduleItemInput[];
}

export interface ScheduleRuleItem {
  scheduleId: string;
  venueId: string;
  weekday: number;
  isOpen: boolean;
  openTime?: string | null;
  closeTime?: string | null;
}

export interface SpecialDateUpsertRequest {
  isOpen: boolean;
  openTime?: string | null;
  closeTime?: string | null;
  remark?: string;
}

export interface SpecialDateRuleItem {
  specialRuleId: string;
  venueId: string;
  businessDate: string;
  isOpen: boolean;
  openTime?: string | null;
  closeTime?: string | null;
  remark: string;
}

export const WEEKDAY_LABEL_MAP: Record<number, string> = {
  1: '周一',
  2: '周二',
  3: '周三',
  4: '周四',
  5: '周五',
  6: '周六',
  7: '周日',
};

export const HOURLY_OPEN_OPTIONS: string[] = Array.from({ length: 23 }, (_, hour) =>
  `${String(hour).padStart(2, '0')}:00`,
);

export const HOURLY_CLOSE_OPTIONS: string[] = Array.from({ length: 23 }, (_, index) =>
  `${String(index + 1).padStart(2, '0')}:00`,
);

export function calculateHourlySlots(openTime?: string | null, closeTime?: string | null): number {
  if (!openTime || !closeTime) {
    return 0;
  }
  const startHour = Number.parseInt(openTime.slice(0, 2), 10);
  const endHour = Number.parseInt(closeTime.slice(0, 2), 10);
  if (!Number.isFinite(startHour) || !Number.isFinite(endHour) || endHour <= startHour) {
    return 0;
  }
  return endHour - startHour;
}

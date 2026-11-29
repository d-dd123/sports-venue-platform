import type { CourtSummary } from '@/types/court';
import type { PriceRuleItem } from '@/types/pricing';
import {
  WEEKDAY_LABEL_MAP,
  type ScheduleRuleItem,
  type SpecialDateRuleItem,
} from '@/types/schedule';
import type { VenueStatus } from '@/types/venue';

export type SlotAvailabilityStatus = 'AVAILABLE' | 'BOOKED' | 'UNAVAILABLE' | 'PENDING_SYNC';

export interface VenueNowParts {
  dateStr: string;
  hour: number;
  minute: number;
}

export interface ResolvedDateSchedule {
  isOpen: boolean;
  openTime: string | null;
  closeTime: string | null;
  isSpecialDate: boolean;
  remark: string;
  closedReason: string;
}

export interface DateOptionItem {
  dateStr: string;
  shortDate: string;
  relativeLabel: string;
  weekdayLabel: string;
  isOpen: boolean;
  hoursText: string;
  isSpecialDate: boolean;
  remark: string;
}

export interface CourtTimeSlotView {
  startTime: string;
  endTime: string;
  price: number | null;
  status: SlotAvailabilityStatus;
  statusLabel: string;
  statusReason: string;
}

export interface CourtDailyPriceSummary {
  minPrice: number | null;
  maxPrice: number | null;
  label: string;
}

function pad2(num: number): string {
  return String(num).padStart(2, '0');
}

function formatHHmm(time?: string | null): string | null {
  if (!time) {
    return null;
  }
  return time.trim().slice(0, 5);
}

function parseDateParts(dateStr: string): [number, number, number] | null {
  const parts = dateStr.split('-').map((p) => Number.parseInt(p, 10));
  if (parts.length !== 3 || parts.some((n) => !Number.isFinite(n))) {
    return null;
  }
  const [y, m, d] = parts;
  if (y === undefined || m === undefined || d === undefined) {
    return null;
  }
  return [y, m, d];
}

/**
 * 获取场馆所在时区的当前日期（YYYY-MM-DD）与时分，若时区异常则回退到本地系统时间。
 */
export function getVenueNowParts(zoneId: string, now: Date = new Date()): VenueNowParts {
  try {
    const formatter = new Intl.DateTimeFormat('en-CA', {
      timeZone: zoneId || 'Asia/Shanghai',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    });
    const partMap: Record<string, string> = {};
    for (const part of formatter.formatToParts(now)) {
      if (part.type !== 'literal') {
        partMap[part.type] = part.value;
      }
    }
    const year = partMap.year;
    const month = partMap.month;
    const day = partMap.day;
    const hour = Number.parseInt(partMap.hour ?? '', 10);
    const minute = Number.parseInt(partMap.minute ?? '', 10);
    if (year && month && day && Number.isFinite(hour) && Number.isFinite(minute)) {
      return {
        dateStr: `${year}-${month}-${day}`,
        hour,
        minute,
      };
    }
  } catch {
    // 无效时区回退至浏览器本地时间
  }

  return {
    dateStr: `${now.getFullYear()}-${pad2(now.getMonth() + 1)}-${pad2(now.getDate())}`,
    hour: now.getHours(),
    minute: now.getMinutes(),
  };
}

/**
 * 基于 YYYY-MM-DD 执行 UTC 安全日历偏移，返回目标 YYYY-MM-DD。
 */
export function addDaysToDateStr(dateStr: string, offsetDays: number): string {
  const parsed = parseDateParts(dateStr);
  if (!parsed) {
    return dateStr;
  }
  const [y, m, d] = parsed;
  const dt = new Date(Date.UTC(y, m - 1, d + offsetDays));
  return `${dt.getUTCFullYear()}-${pad2(dt.getUTCMonth() + 1)}-${pad2(dt.getUTCDate())}`;
}

/**
 * 计算 YYYY-MM-DD 对应的 ISO 星期（1=周一 ... 7=周日）。
 */
export function getIsoWeekdayFromDateStr(dateStr: string): number {
  const parsed = parseDateParts(dateStr);
  if (!parsed) {
    return 1;
  }
  const [y, m, d] = parsed;
  const dt = new Date(Date.UTC(y, m - 1, d));
  const jsDay = dt.getUTCDay();
  return jsDay === 0 ? 7 : jsDay;
}

/**
 * 格式化本地 Date 为 YYYY-MM-DD（供 Element Plus disabled-date 比较使用）。
 */
export function formatLocalCalendarDateStr(date: Date): string {
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`;
}

/**
 * 格式化普通用户可见的单价金额。
 */
export function formatConsumerPrice(amount: number): string {
  return `¥ ${Number(amount).toFixed(2)}`;
}

/**
 * 按“特殊日期优先于常规星期”计算指定日期的有效营业排期。
 */
export function resolveDateSchedule(
  dateStr: string,
  schedules: ScheduleRuleItem[],
  specialDates: SpecialDateRuleItem[],
): ResolvedDateSchedule {
  const special = specialDates.find((item) => item.businessDate === dateStr);
  if (special) {
    const openTime = special.isOpen ? formatHHmm(special.openTime) : null;
    const closeTime = special.isOpen ? formatHHmm(special.closeTime) : null;
    const remark = special.remark?.trim() ?? '';
    return {
      isOpen: special.isOpen,
      openTime,
      closeTime,
      isSpecialDate: true,
      remark,
      closedReason: special.isOpen
        ? ''
        : remark
          ? `当日闭馆（${remark}）`
          : '当日特殊安排闭馆',
    };
  }

  const weekday = getIsoWeekdayFromDateStr(dateStr);
  const weekly = schedules.find((item) => item.weekday === weekday);
  if (weekly) {
    const openTime = weekly.isOpen ? formatHHmm(weekly.openTime) : null;
    const closeTime = weekly.isOpen ? formatHHmm(weekly.closeTime) : null;
    return {
      isOpen: weekly.isOpen,
      openTime,
      closeTime,
      isSpecialDate: false,
      remark: '',
      closedReason: weekly.isOpen ? '' : '常规休馆',
    };
  }

  return {
    isOpen: false,
    openTime: null,
    closeTime: null,
    isSpecialDate: false,
    remark: '',
    closedReason: '暂未公布营业时间',
  };
}

/**
 * 构建默认未来 N 天（如 7 天）的日期选择栏数据。
 */
export function buildUpcomingDateOptions(
  baseDateStr: string,
  days: number,
  schedules: ScheduleRuleItem[],
  specialDates: SpecialDateRuleItem[],
): DateOptionItem[] {
  const items: DateOptionItem[] = [];
  for (let offset = 0; offset < days; offset += 1) {
    const dateStr = addDaysToDateStr(baseDateStr, offset);
    const isoWeekday = getIsoWeekdayFromDateStr(dateStr);
    const weekdayLabel = WEEKDAY_LABEL_MAP[isoWeekday] ?? `周${isoWeekday}`;
    const relativeLabel =
      offset === 0 ? '今天' : offset === 1 ? '明天' : offset === 2 ? '后天' : weekdayLabel;
    const shortDate = dateStr.length >= 10 ? `${dateStr.slice(5, 7)}/${dateStr.slice(8, 10)}` : dateStr;
    const schedule = resolveDateSchedule(dateStr, schedules, specialDates);
    const hoursText =
      schedule.isOpen && schedule.openTime && schedule.closeTime
        ? `${schedule.openTime}-${schedule.closeTime}`
        : schedule.isSpecialDate
          ? '当日闭馆'
          : '休馆';

    items.push({
      dateStr,
      shortDate,
      relativeLabel,
      weekdayLabel,
      isOpen: schedule.isOpen,
      hoursText,
      isSpecialDate: schedule.isSpecialDate,
      remark: schedule.remark,
    });
  }
  return items;
}

/**
 * 计算单个场地单个 60 分钟时间片的最终生效价格（内部按优先级自动裁决，不向前端暴露规则维度概念）。
 */
export function resolveEffectiveSlotPrice(
  court: CourtSummary,
  dateStr: string,
  weekday: number,
  slotStart: string,
  slotEnd: string,
  priceRules: PriceRuleItem[],
): number | null {
  const matchesSlot = (rule: PriceRuleItem): boolean => {
    const start = formatHHmm(rule.startTime);
    const end = formatHHmm(rule.endTime);
    if (!start || !end) {
      return false;
    }
    return start <= slotStart && end >= slotEnd;
  };

  const courtSpecial = priceRules.find(
    (rule) =>
      rule.priceScope === 'COURT' &&
      rule.courtId === court.courtId &&
      rule.calendarScope === 'SPECIAL_DATE' &&
      rule.businessDate === dateStr &&
      matchesSlot(rule),
  );
  if (courtSpecial) {
    return Number(courtSpecial.amount);
  }

  const courtWeekly = priceRules.find(
    (rule) =>
      rule.priceScope === 'COURT' &&
      rule.courtId === court.courtId &&
      rule.calendarScope === 'WEEKLY' &&
      rule.weekday === weekday &&
      matchesSlot(rule),
  );
  if (courtWeekly) {
    return Number(courtWeekly.amount);
  }

  const sportSpecial = priceRules.find(
    (rule) =>
      rule.priceScope === 'SPORT_TYPE' &&
      rule.sportType === court.sportType &&
      rule.calendarScope === 'SPECIAL_DATE' &&
      rule.businessDate === dateStr &&
      matchesSlot(rule),
  );
  if (sportSpecial) {
    return Number(sportSpecial.amount);
  }

  const sportWeekly = priceRules.find(
    (rule) =>
      rule.priceScope === 'SPORT_TYPE' &&
      rule.sportType === court.sportType &&
      rule.calendarScope === 'WEEKLY' &&
      rule.weekday === weekday &&
      matchesSlot(rule),
  );
  if (sportWeekly) {
    return Number(sportWeekly.amount);
  }

  return null;
}

/**
 * 切分指定场地在目标营业日下的整点 60 分钟时间片，计算最终价格，并诚实标记当前状态（不伪造可预约/已约满）。
 */
export function buildCourtTimeSlots(params: {
  court: CourtSummary;
  dateStr: string;
  venueStatus: VenueStatus;
  venueNow: VenueNowParts;
  schedules: ScheduleRuleItem[];
  specialDates: SpecialDateRuleItem[];
  priceRules: PriceRuleItem[];
}): { schedule: ResolvedDateSchedule; slots: CourtTimeSlotView[] } {
  const { court, dateStr, venueStatus, venueNow, schedules, specialDates, priceRules } = params;
  const schedule = resolveDateSchedule(dateStr, schedules, specialDates);
  if (!schedule.isOpen || !schedule.openTime || !schedule.closeTime) {
    return { schedule, slots: [] };
  }

  const openHour = Number.parseInt(schedule.openTime.slice(0, 2), 10);
  const closeHour = Number.parseInt(schedule.closeTime.slice(0, 2), 10);
  if (!Number.isFinite(openHour) || !Number.isFinite(closeHour) || openHour >= closeHour) {
    return { schedule, slots: [] };
  }

  const weekday = getIsoWeekdayFromDateStr(dateStr);
  const slots: CourtTimeSlotView[] = [];

  for (let hour = openHour; hour < closeHour; hour += 1) {
    const startTime = `${pad2(hour)}:00`;
    const endTime = `${pad2(hour + 1)}:00`;
    const price = resolveEffectiveSlotPrice(court, dateStr, weekday, startTime, endTime, priceRules);

    let status: SlotAvailabilityStatus;
    let statusLabel: string;
    let statusReason: string;

    if (venueStatus === 'PAUSED') {
      status = 'UNAVAILABLE';
      statusLabel = '不可预约';
      statusReason = '场馆暂停营业';
    } else if (dateStr < venueNow.dateStr || (dateStr === venueNow.dateStr && hour <= venueNow.hour)) {
      status = 'UNAVAILABLE';
      statusLabel = '不可预约';
      statusReason = '已过可约时段';
    } else if (price === null) {
      status = 'UNAVAILABLE';
      statusLabel = '不可预约';
      statusReason = '暂未定价';
    } else {
      status = 'PENDING_SYNC';
      statusLabel = '待接入预约';
      statusReason = '实时余量待预约服务接入';
    }

    slots.push({
      startTime,
      endTime,
      price,
      status,
      statusLabel,
      statusReason,
    });
  }

  return { schedule, slots };
}

/**
 * 汇总某个场地在指定营业日内的最终价格起步/区间文案。
 */
export function summarizeCourtDailyPrice(
  court: CourtSummary,
  dateStr: string,
  schedules: ScheduleRuleItem[],
  specialDates: SpecialDateRuleItem[],
  priceRules: PriceRuleItem[],
): CourtDailyPriceSummary {
  const schedule = resolveDateSchedule(dateStr, schedules, specialDates);
  if (!schedule.isOpen || !schedule.openTime || !schedule.closeTime) {
    return {
      minPrice: null,
      maxPrice: null,
      label: schedule.closedReason,
    };
  }

  const openHour = Number.parseInt(schedule.openTime.slice(0, 2), 10);
  const closeHour = Number.parseInt(schedule.closeTime.slice(0, 2), 10);
  if (!Number.isFinite(openHour) || !Number.isFinite(closeHour) || openHour >= closeHour) {
    return {
      minPrice: null,
      maxPrice: null,
      label: '暂未定价',
    };
  }

  const weekday = getIsoWeekdayFromDateStr(dateStr);
  let minPrice: number | null = null;
  let maxPrice: number | null = null;

  for (let hour = openHour; hour < closeHour; hour += 1) {
    const startTime = `${pad2(hour)}:00`;
    const endTime = `${pad2(hour + 1)}:00`;
    const price = resolveEffectiveSlotPrice(court, dateStr, weekday, startTime, endTime, priceRules);
    if (price !== null) {
      minPrice = minPrice === null ? price : Math.min(minPrice, price);
      maxPrice = maxPrice === null ? price : Math.max(maxPrice, price);
    }
  }

  if (minPrice === null || maxPrice === null) {
    return {
      minPrice: null,
      maxPrice: null,
      label: '暂未定价',
    };
  }

  if (minPrice === maxPrice) {
    return {
      minPrice,
      maxPrice,
      label: `${formatConsumerPrice(minPrice)} / 时`,
    };
  }

  return {
    minPrice,
    maxPrice,
    label: `${formatConsumerPrice(minPrice)} 起 / 时`,
  };
}

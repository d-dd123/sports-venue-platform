import type {
  CourtAvailabilityItem,
  SlotAvailabilityStatus,
  SlotUnavailableReason,
} from '@/types/availability';
import {
  WEEKDAY_LABEL_MAP,
  type ScheduleRuleItem,
  type SpecialDateRuleItem,
} from '@/types/schedule';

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

export interface CourtAvailabilityPriceSummary {
  minPrice: number | null;
  maxPrice: number | null;
  availableCount: number;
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
 * 格式化普通用户可见的单价或合计金额（精确到分）。
 */
export function formatConsumerPrice(amount: number): string {
  return `¥ ${Number(amount).toFixed(2)}`;
}

/**
 * 按“特殊日期优先于常规星期”计算指定日期的营业排期展示文案（用于未来 7 天日期栏预览）。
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
 * 汇总后端 availability 接口返回的场地价格区间与当前可预约时间片数量。
 */
export function summarizeCourtAvailabilityPrice(
  court: CourtAvailabilityItem,
  isOpen: boolean,
  closedReason: string,
): CourtAvailabilityPriceSummary {
  if (!isOpen) {
    return {
      minPrice: null,
      maxPrice: null,
      availableCount: 0,
      label: closedReason || '当日休馆',
    };
  }

  let availableCount = 0;
  let minPrice: number | null = null;
  let maxPrice: number | null = null;

  for (const slot of court.slots) {
    if (slot.status === 'AVAILABLE') {
      availableCount += 1;
    }
    if (slot.unitAmount !== null && slot.unitAmount !== undefined) {
      const price = Number(slot.unitAmount);
      if (Number.isFinite(price)) {
        minPrice = minPrice === null ? price : Math.min(minPrice, price);
        maxPrice = maxPrice === null ? price : Math.max(maxPrice, price);
      }
    }
  }

  if (minPrice === null || maxPrice === null) {
    return {
      minPrice: null,
      maxPrice: null,
      availableCount,
      label: '暂未定价',
    };
  }

  return {
    minPrice,
    maxPrice,
    availableCount,
    label:
      minPrice === maxPrice
        ? `${formatConsumerPrice(minPrice)} / 时`
        : `${formatConsumerPrice(minPrice)} 起 / 时`,
  };
}

/**
 * 格式化时间片状态徽标与不可预约原因文案。
 */
export function getSlotStatusDisplay(
  status: SlotAvailabilityStatus,
  reason: SlotUnavailableReason | null,
): { badge: string; reasonText: string } {
  if (status === 'AVAILABLE') {
    return { badge: '可预约', reasonText: '' };
  }
  if (status === 'BOOKED') {
    return { badge: '已约满', reasonText: '已被占用' };
  }
  switch (reason) {
    case 'VENUE_PAUSED':
      return { badge: '不可预约', reasonText: '场馆暂停营业' };
    case 'PAST_SLOT':
      return { badge: '不可预约', reasonText: '已过可约时段' };
    case 'NO_PRICE':
      return { badge: '不可预约', reasonText: '暂未定价' };
    default:
      return { badge: '不可预约', reasonText: '暂不可预约' };
  }
}

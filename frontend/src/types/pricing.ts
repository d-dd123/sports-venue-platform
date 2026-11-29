import { WEEKDAY_LABEL_MAP } from '@/types/schedule';
import type { SportType } from '@/types/venue';

export type PriceScope = 'SPORT_TYPE' | 'COURT';

export type CalendarScope = 'WEEKLY' | 'SPECIAL_DATE';

export interface PriceRuleItem {
  priceRuleId: string;
  venueId: string;
  priceScope: PriceScope;
  sportType?: SportType | null;
  courtId?: string | null;
  calendarScope: CalendarScope;
  weekday?: number | null;
  businessDate?: string | null;
  startTime: string;
  endTime: string;
  amount: number;
}

export interface PriceRuleUpsertRequest {
  priceScope: PriceScope;
  sportType?: SportType;
  courtId?: string;
  calendarScope: CalendarScope;
  weekday?: number;
  businessDate?: string;
  startTime: string;
  endTime: string;
  amount: number;
}

export interface PriceRuleSummary {
  totalCount: number;
  weeklyCount: number;
  weeklyCoveredDays: number;
  specialDateCount: number;
  minAmount: number | null;
  maxAmount: number | null;
  configured: boolean;
}

export interface PriceRuleEditorTarget {
  priceScope: PriceScope;
  sportType?: SportType;
  courtId?: string;
  title: string;
  subtitle: string;
}

/**
 * 格式化单个时间片价格金额（精确到两位小数）。
 */
export function formatPriceAmount(amount: number): string {
  return `¥ ${Number(amount).toFixed(2)}`;
}

/**
 * 格式化价格区间摘要文案（如 ¥ 60.00 / 时 或 ¥ 40.00 ~ ¥ 80.00 / 时）。
 */
export function formatPriceRange(minAmount: number | null, maxAmount: number | null): string {
  if (minAmount === null || maxAmount === null) {
    return '未配置';
  }
  if (minAmount === maxAmount) {
    return `¥ ${minAmount.toFixed(2)} / 时`;
  }
  return `¥ ${minAmount.toFixed(2)} ~ ¥ ${maxAmount.toFixed(2)} / 时`;
}

/**
 * 统计指定维度价格规则集合的数量、覆盖星期天数及最低/最高单价。
 */
export function summarizePriceRules(rules: PriceRuleItem[]): PriceRuleSummary {
  let weeklyCount = 0;
  let specialDateCount = 0;
  const coveredWeekdays = new Set<number>();
  let minAmount: number | null = null;
  let maxAmount: number | null = null;

  for (const rule of rules) {
    if (rule.calendarScope === 'WEEKLY') {
      weeklyCount += 1;
      if (typeof rule.weekday === 'number' && rule.weekday >= 1 && rule.weekday <= 7) {
        coveredWeekdays.add(rule.weekday);
      }
    } else if (rule.calendarScope === 'SPECIAL_DATE') {
      specialDateCount += 1;
    }

    const amount = Number(rule.amount);
    if (Number.isFinite(amount)) {
      minAmount = minAmount === null ? amount : Math.min(minAmount, amount);
      maxAmount = maxAmount === null ? amount : Math.max(maxAmount, amount);
    }
  }

  return {
    totalCount: rules.length,
    weeklyCount,
    weeklyCoveredDays: coveredWeekdays.size,
    specialDateCount,
    minAmount,
    maxAmount,
    configured: rules.length > 0,
  };
}

/**
 * 将 YYYY-MM-DD 日期字符串解析为本地星期中文标签（如“周一”）。
 */
export function formatBusinessDateWeekday(dateStr?: string | null): string {
  if (!dateStr) {
    return '';
  }
  const parts = dateStr.split('-').map((p) => Number.parseInt(p, 10));
  if (parts.length !== 3 || parts.some((n) => !Number.isFinite(n))) {
    return '';
  }
  const [y, m, d] = parts;
  if (y === undefined || m === undefined || d === undefined) {
    return '';
  }
  const date = new Date(y, m - 1, d);
  const jsDay = date.getDay();
  const isoWeekday = jsDay === 0 ? 7 : jsDay;
  return WEEKDAY_LABEL_MAP[isoWeekday] ?? '';
}

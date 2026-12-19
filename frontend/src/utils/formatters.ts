/**
 * 全站公共数据格式化工具（收口金额、时间、场馆时区时段、倒计时与行政区划去重逻辑）。
 * 所有展示数值在模板中配合 `.num-tabular` 使用，确保等宽纵向对齐。
 */

export function formatCurrency(amount: number | string | null | undefined): string {
  if (amount === null || amount === undefined || amount === '') {
    return '¥0.00';
  }
  const numeric = Number(amount);
  if (!Number.isFinite(numeric)) {
    return '¥0.00';
  }
  return `¥${numeric.toFixed(2)}`;
}

export function formatCurrencyCompact(amount: number | string | null | undefined): string {
  if (amount === null || amount === undefined || amount === '') {
    return '¥0';
  }
  const numeric = Number(amount);
  if (!Number.isFinite(numeric)) {
    return '¥0';
  }
  return Number.isInteger(numeric) ? `¥${numeric}` : `¥${numeric.toFixed(2)}`;
}

export function formatDateTime(iso?: string | null, zoneId?: string): string {
  if (!iso) {
    return '—';
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  try {
    const formatter = new Intl.DateTimeFormat('zh-CN', {
      timeZone: zoneId || undefined,
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    });
    const parts: Record<string, string> = {};
    for (const part of formatter.formatToParts(date)) {
      if (part.type !== 'literal') {
        parts[part.type] = part.value;
      }
    }
    return `${parts.year}-${parts.month}-${parts.day} ${parts.hour}:${parts.minute}`;
  } catch {
    return iso;
  }
}

export function formatDateTimeSeconds(iso?: string | null, zoneId?: string): string {
  if (!iso) {
    return '—';
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  try {
    const formatter = new Intl.DateTimeFormat('zh-CN', {
      timeZone: zoneId || undefined,
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      second: '2-digit',
      hourCycle: 'h23',
    });
    const parts: Record<string, string> = {};
    for (const part of formatter.formatToParts(date)) {
      if (part.type !== 'literal') {
        parts[part.type] = part.value;
      }
    }
    return `${parts.year}-${parts.month}-${parts.day} ${parts.hour}:${parts.minute}:${parts.second}`;
  } catch {
    return iso;
  }
}

export function formatTimeInZone(iso?: string | null, zoneId = 'Asia/Shanghai'): string {
  if (!iso) {
    return '--:--';
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return '--:--';
  }
  try {
    const formatter = new Intl.DateTimeFormat('zh-CN', {
      timeZone: zoneId || 'Asia/Shanghai',
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    });
    const parts: Record<string, string> = {};
    for (const part of formatter.formatToParts(date)) {
      if (part.type !== 'literal') {
        parts[part.type] = part.value;
      }
    }
    return `${parts.hour}:${parts.minute}`;
  } catch {
    return '--:--';
  }
}

export function formatSlotTimeRange(
  startUtc?: string | null,
  endUtc?: string | null,
  zoneId = 'Asia/Shanghai',
): string {
  if (!startUtc) {
    return '—';
  }
  const start = new Date(startUtc);
  if (Number.isNaN(start.getTime())) {
    return '—';
  }
  const endIso = endUtc || new Date(start.getTime() + 60 * 60 * 1000).toISOString();
  return `${formatTimeInZone(startUtc, zoneId)}–${formatTimeInZone(endIso, zoneId)}`;
}

export function formatCountdown(remainingMs: number): string {
  const safeSeconds = Math.max(0, Math.floor(remainingMs / 1000));
  const minutes = Math.floor(safeSeconds / 60);
  const seconds = safeSeconds % 60;
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`;
}

/**
 * 合并省/市/区展示文案，自动去重直辖市重复前缀（如“上海市 上海市 浦东新区” -> “上海市 浦东新区”）。
 */
export function formatVenueRegion(
  province?: string | null,
  city?: string | null,
  district?: string | null,
): string {
  const tokens: string[] = [];
  for (const raw of [province, city, district]) {
    const trimmed = raw?.trim();
    if (trimmed && !tokens.includes(trimmed)) {
      tokens.push(trimmed);
    }
  }
  return tokens.join(' ');
}

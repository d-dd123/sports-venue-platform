import type { ApiFieldError } from '@/types/api';

const PHONE_PATTERN = /^[0-9]{11}$/;
// 与后端 @Pattern(regexp = "^[\\p{L}\\p{N}_-]+$") 保持一致的 Unicode 字母/数字/下划线/连字符校验
const NICKNAME_PATTERN = /^[\p{L}\p{N}_-]+$/u;

const utf8Encoder = new TextEncoder();

export function countCodePoints(value: string): number {
  return Array.from(value).length;
}

export function getUtf8ByteLength(value: string): number {
  return utf8Encoder.encode(value).length;
}

/**
 * 将后端 ApiResult.details 格式化为简洁可读的错误提示列表。
 */
export function formatFieldErrors(details?: ApiFieldError[]): string {
  if (!details || details.length === 0) {
    return '';
  }
  return details
    .map((item) => item.message || `${item.field}: 参数无效`)
    .join('；');
}

/**
 * 框架无关的纯校验函数（返回空字符串表示通过，否则返回错误提示文案），供全站表单组件统一复用。
 */
export function validatePhoneValue(value: string, emptyMessage = '请输入 11 位手机号'): string {
  const normalized = (value ?? '').trim();
  if (!normalized) {
    return emptyMessage;
  }
  if (!PHONE_PATTERN.test(normalized)) {
    return '手机号必须是 11 位数字';
  }
  return '';
}

export function validatePasswordValue(value: string, emptyMessage = '请输入密码'): string {
  const raw = value ?? '';
  if (!raw) {
    return emptyMessage;
  }
  if (countCodePoints(raw) < 8) {
    return '密码至少需要 8 个字符';
  }
  if (getUtf8ByteLength(raw) > 72) {
    return '密码不能超过 72 个 UTF-8 字节';
  }
  return '';
}

export function validateConfirmPasswordValue(password: string, confirmPassword: string): string {
  if (!confirmPassword) {
    return '请再次输入密码以确认';
  }
  if (confirmPassword !== password) {
    return '两次输入的密码不一致';
  }
  return '';
}

export function validateNicknameValue(value: string, required: boolean): string {
  const trimmed = (value ?? '').trim();
  if (trimmed.length === 0) {
    return required ? '请输入昵称' : '';
  }
  const len = countCodePoints(trimmed);
  if (len < 2 || len > 32) {
    return '昵称长度必须为 2 至 32 个字符';
  }
  if (!NICKNAME_PATTERN.test(trimmed)) {
    return '昵称只能包含字母、数字、下划线或连字符';
  }
  return '';
}

export function validateRequiredText(value: string, label: string, maxLength: number): string {
  const trimmed = (value ?? '').trim();
  if (!trimmed) {
    return `请输入${label}`;
  }
  if (countCodePoints(trimmed) > maxLength) {
    return `${label}不能超过 ${maxLength} 个字符`;
  }
  return '';
}

export function mapApiFieldErrors(details?: ApiFieldError[]): Record<string, string> {
  const result: Record<string, string> = {};
  if (!details || details.length === 0) {
    return result;
  }
  for (const item of details) {
    if (item.field && !result[item.field]) {
      result[item.field] = item.message || '参数格式无效';
    }
  }
  return result;
}

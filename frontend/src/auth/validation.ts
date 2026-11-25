import type { FormItemRule } from 'element-plus';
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

export const phoneRules: FormItemRule[] = [
  {
    required: true,
    validator: (_rule, value: string, callback) => {
      const normalized = value ?? '';
      if (!normalized) {
        callback(new Error('请输入登录手机号'));
        return;
      }
      if (!PHONE_PATTERN.test(normalized)) {
        callback(new Error('手机号必须是 11 位数字'));
        return;
      }
      callback();
    },
    trigger: ['blur', 'change'],
  },
];

export const passwordRules: FormItemRule[] = [
  {
    required: true,
    validator: (_rule, value: string, callback) => {
      const raw = value ?? '';
      if (!raw) {
        callback(new Error('请输入登录密码'));
        return;
      }
      if (countCodePoints(raw) < 8) {
        callback(new Error('密码至少需要 8 个字符'));
        return;
      }
      if (getUtf8ByteLength(raw) > 72) {
        callback(new Error('密码不能超过 72 个 UTF-8 字节'));
        return;
      }
      callback();
    },
    trigger: ['blur', 'change'],
  },
];

export const currentPasswordRules: FormItemRule[] = [
  {
    required: true,
    validator: (_rule, value: string, callback) => {
      const raw = value ?? '';
      if (!raw) {
        callback(new Error('请输入当前密码'));
        return;
      }
      if (countCodePoints(raw) < 8) {
        callback(new Error('当前密码至少需要 8 个字符'));
        return;
      }
      if (getUtf8ByteLength(raw) > 72) {
        callback(new Error('当前密码不能超过 72 个 UTF-8 字节'));
        return;
      }
      callback();
    },
    trigger: ['blur', 'change'],
  },
];

function validateNicknameFormat(raw: string, callback: (error?: Error) => void): void {
  const len = countCodePoints(raw);
  if (len < 2 || len > 32) {
    callback(new Error('昵称长度必须为 2 至 32 个字符'));
    return;
  }
  if (!NICKNAME_PATTERN.test(raw)) {
    callback(new Error('昵称只能包含字母、数字、下划线或连字符'));
    return;
  }
  callback();
}

export const optionalNicknameRules: FormItemRule[] = [
  {
    validator: (_rule, value: string, callback) => {
      const raw = value ?? '';
      // 注册时留空或未填写则提交 null，由后端生成默认昵称
      if (raw.length === 0) {
        callback();
        return;
      }
      validateNicknameFormat(raw, callback);
    },
    trigger: ['blur', 'change'],
  },
];

export const requiredNicknameRules: FormItemRule[] = [
  {
    required: true,
    validator: (_rule, value: string, callback) => {
      const raw = value ?? '';
      if (raw.length === 0) {
        callback(new Error('请输入昵称'));
        return;
      }
      validateNicknameFormat(raw, callback);
    },
    trigger: ['blur', 'change'],
  },
];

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

import type { StoredTokens, TokenPair } from '@/types/auth';

const TOKEN_STORAGE_KEY = 'svp_auth_tokens_v1';

/**
 * 提前 90 秒判定 Access Token 临近过期，配合后端“刷新后旧 Access Token 仍可用至自身过期”的特性实现平滑预刷新。
 */
const DEFAULT_ACCESS_EXPIRY_BUFFER_MS = 90_000;

export function readStoredTokens(): StoredTokens | null {
  try {
    const raw = window.localStorage.getItem(TOKEN_STORAGE_KEY);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<StoredTokens>;
    if (
      !parsed ||
      typeof parsed.accessToken !== 'string' ||
      !parsed.accessToken ||
      typeof parsed.refreshToken !== 'string' ||
      !parsed.refreshToken ||
      typeof parsed.accessTokenExpiresAt !== 'number' ||
      typeof parsed.refreshTokenExpiresAt !== 'number'
    ) {
      clearStoredTokens();
      return null;
    }
    return parsed as StoredTokens;
  } catch {
    clearStoredTokens();
    return null;
  }
}

export function saveTokenPair(tokenPair: TokenPair, now = Date.now()): StoredTokens {
  const stored: StoredTokens = {
    ...tokenPair,
    accessTokenExpiresAt: now + tokenPair.accessTokenExpiresIn * 1000,
    refreshTokenExpiresAt: now + tokenPair.refreshTokenExpiresIn * 1000,
    updatedAt: now,
  };
  window.localStorage.setItem(TOKEN_STORAGE_KEY, JSON.stringify(stored));
  return stored;
}

export function clearStoredTokens(): void {
  window.localStorage.removeItem(TOKEN_STORAGE_KEY);
}

export function isAccessTokenExpiringSoon(
  tokens: StoredTokens | null,
  bufferMs = DEFAULT_ACCESS_EXPIRY_BUFFER_MS,
  now = Date.now(),
): boolean {
  if (!tokens) {
    return true;
  }
  return tokens.accessTokenExpiresAt - now <= bufferMs;
}

export function isRefreshTokenUsable(tokens: StoredTokens | null, now = Date.now()): boolean {
  if (!tokens || !tokens.refreshToken) {
    return false;
  }
  return tokens.refreshTokenExpiresAt > now;
}

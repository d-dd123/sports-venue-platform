export type RoleCode = 'USER' | 'MERCHANT' | 'PLATFORM_ADMIN';

export type AccountStatus = 'ACTIVE' | 'DISABLED';

/**
 * 对应 OpenAPI UserProfile：userId 严格以十进制字符串处理，避免 JS 精度丢失。
 */
export interface UserProfile {
  userId: string;
  phone: string;
  nickname: string;
  accountStatus: AccountStatus;
  roles: RoleCode[];
}

/**
 * 对应 OpenAPI TokenPair
 */
export interface TokenPair {
  tokenType: 'Bearer' | string;
  accessToken: string;
  accessTokenExpiresIn: number;
  refreshToken: string;
  refreshTokenExpiresIn: number;
}

/**
 * 对应 OpenAPI AuthResult（注册 201 与登录 200 共用）
 */
export interface AuthResult {
  user: UserProfile;
  tokens: TokenPair;
}

/**
 * 对应 POST /api/users 请求体
 */
export interface RegisterRequest {
  phone: string;
  password: string;
  nickname: string | null;
}

/**
 * 对应 POST /api/auth/sessions 请求体
 */
export interface LoginRequest {
  phone: string;
  password: string;
}

/**
 * 对应 POST /api/auth/tokens/refresh 请求体
 */
export interface RefreshRequest {
  refreshToken: string;
}

/**
 * 对应 PATCH /api/users/me/nickname 请求体
 */
export interface NicknameUpdateRequest {
  nickname: string;
}

/**
 * 对应 PATCH /api/users/me/phone 请求体
 */
export interface PhoneChangeRequest {
  currentPassword: string;
  newPhone: string;
}

/**
 * 对应 PATCH /api/users/me/password 请求体
 */
export interface PasswordChangeRequest {
  currentPassword: string;
  newPassword: string;
}

/**
 * 本地持久化保存的双令牌及估算过期时间戳（毫秒）
 */
export interface StoredTokens extends TokenPair {
  accessTokenExpiresAt: number;
  refreshTokenExpiresAt: number;
  updatedAt: number;
}

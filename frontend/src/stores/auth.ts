import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import { authApi } from '@/api/auth';
import { accountApi } from '@/api/account';
import {
  clearStoredTokens,
  isRefreshTokenUsable,
  readStoredTokens,
  saveTokenPair,
} from '@/auth/tokenStorage';
import { isApiRequestError } from '@/types/api';
import type {
  AuthResult,
  LoginRequest,
  NicknameUpdateRequest,
  PasswordChangeRequest,
  PhoneChangeRequest,
  RegisterRequest,
  RoleCode,
  StoredTokens,
  UserProfile,
} from '@/types/auth';

export const useAuthStore = defineStore('auth', () => {
  const user = ref<UserProfile | null>(null);
  const tokens = ref<StoredTokens | null>(readStoredTokens());
  const initialized = ref(false);
  const bootstrapping = ref(false);
  const loggingOut = ref(false);
  const bootstrapError = ref<string | null>(null);

  let bootstrapPromise: Promise<void> | null = null;

  /**
   * 以有效认证凭据或已拉取到的用户资料作为已登录状态依据：
   * 若启动时后端暂不可用（503/网络异常），保留本地凭据以便页面展示重试，不误清空会话。
   */
  const isAuthenticated = computed(() => {
    if (user.value) {
      return Boolean(tokens.value?.accessToken);
    }
    return isRefreshTokenUsable(tokens.value);
  });

  const userRoles = computed<RoleCode[]>(() => user.value?.roles ?? []);

  function applyAuthResult(result: AuthResult): void {
    user.value = result.user;
    tokens.value = saveTokenPair(result.tokens);
    bootstrapError.value = null;
    initialized.value = true;
  }

  function clearAuthState(): void {
    clearStoredTokens();
    user.value = null;
    tokens.value = null;
    bootstrapError.value = null;
  }

  function syncTokensFromStorage(updated: StoredTokens): void {
    tokens.value = updated;
  }

  function hasRole(requiredRoles?: RoleCode[]): boolean {
    if (!requiredRoles || requiredRoles.length === 0) {
      return true;
    }
    return requiredRoles.some((role) => userRoles.value.includes(role));
  }

  /**
   * 应用启动或刷新页面时恢复认证状态：
   * 若本地存在可用凭据，请求 GET /api/users/me 验证并同步用户资料（必要时由 Axios 自动轮换刷新）。
   */
  async function bootstrap(): Promise<void> {
    if (initialized.value) {
      return;
    }
    if (bootstrapPromise) {
      return bootstrapPromise;
    }

    bootstrapPromise = (async () => {
      bootstrapping.value = true;
      bootstrapError.value = null;

      try {
        const stored = readStoredTokens();
        tokens.value = stored;

        if (!stored || !isRefreshTokenUsable(stored)) {
          clearAuthState();
          return;
        }

        const profile = await accountApi.getCurrentUser();
        user.value = profile;
        tokens.value = readStoredTokens();
      } catch (error) {
        if (isApiRequestError(error) && error.status === 401) {
          clearAuthState();
        } else if (isApiRequestError(error)) {
          // 503 或网络故障时保留本地 Token，交给工作区展示友好重试入口
          bootstrapError.value = error.message;
        } else {
          bootstrapError.value = '恢复登录状态失败，请重试';
        }
      } finally {
        bootstrapping.value = false;
        initialized.value = true;
        bootstrapPromise = null;
      }
    })();

    return bootstrapPromise;
  }

  async function login(payload: LoginRequest): Promise<UserProfile> {
    const result = await authApi.login(payload);
    applyAuthResult(result);
    return result.user;
  }

  async function register(payload: RegisterRequest): Promise<UserProfile> {
    const result = await authApi.register(payload);
    applyAuthResult(result);
    return result.user;
  }

  async function fetchCurrentUser(): Promise<UserProfile> {
    const profile = await accountApi.getCurrentUser();
    user.value = profile;
    tokens.value = readStoredTokens();
    bootstrapError.value = null;
    return profile;
  }

  /**
   * 修改当前用户昵称并同步刷新前端用户资料。
   */
  async function updateNickname(payload: NicknameUpdateRequest): Promise<UserProfile> {
    const profile = await accountApi.updateNickname(payload);
    user.value = profile;
    return profile;
  }

  /**
   * 验证当前密码后更换登录手机号：
   * 若手机号发生实际变更，后端会递增 token_version 使旧令牌失效，随后自动使用新手机号与当前密码重新登录；
   * 若自动重登失败则回退为清空本地会话以引导手动重登；
   * 若提交与当前相同的手机号（空操作），保留现有会话。
   */
  async function changePhone(
    payload: PhoneChangeRequest,
  ): Promise<{ profile: UserProfile; phoneChanged: boolean; reloggedIn: boolean }> {
    const previousPhone = user.value?.phone;
    const profile = await accountApi.changePhone(payload);
    const phoneChanged = previousPhone !== profile.phone;

    if (!phoneChanged) {
      user.value = profile;
      return { profile, phoneChanged: false, reloggedIn: false };
    }

    try {
      const authResult = await authApi.login({
        phone: profile.phone,
        password: payload.currentPassword,
      });
      applyAuthResult(authResult);
      return { profile: authResult.user, phoneChanged: true, reloggedIn: true };
    } catch {
      clearAuthState();
      initialized.value = true;
      return { profile, phoneChanged: true, reloggedIn: false };
    }
  }

  /**
   * 验证当前密码后修改登录密码：
   * 修改成功后后端递增 token_version 使全部设备令牌失效，清理本地会话以便跳转重新登录。
   */
  async function changePassword(payload: PasswordChangeRequest): Promise<void> {
    await accountApi.changePassword(payload);
    clearAuthState();
    initialized.value = true;
  }

  /**
   * 退出当前设备会话：
   * 仅当后端返回 204 成功，或服务端已判定会话失效（401）时才清理本地会话；
   * 若后端返回 503 或网络中断，遵循 Fail-Closed 抛出异常提示用户，不伪造退出成功。
   */
  async function logout(): Promise<void> {
    if (loggingOut.value) {
      return;
    }
    loggingOut.value = true;
    try {
      await authApi.logout();
      clearAuthState();
    } catch (error) {
      if (isApiRequestError(error) && error.status === 401) {
        clearAuthState();
        return;
      }
      throw error;
    } finally {
      loggingOut.value = false;
    }
  }

  function handleSessionInvalidated(): void {
    clearAuthState();
    initialized.value = true;
  }

  return {
    user,
    tokens,
    initialized,
    bootstrapping,
    loggingOut,
    bootstrapError,
    isAuthenticated,
    userRoles,
    hasRole,
    bootstrap,
    login,
    register,
    fetchCurrentUser,
    updateNickname,
    changePhone,
    changePassword,
    logout,
    syncTokensFromStorage,
    handleSessionInvalidated,
    clearAuthState,
  };
});

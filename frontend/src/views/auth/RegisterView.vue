<script setup lang="ts">
import { computed, nextTick, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { Lock, Phone, User } from 'lucide-vue-next';
import { AppButton, AppInlineAlert, AppInput } from '@/components/ui';
import AuthLayout from '@/layouts/AuthLayout.vue';
import {
  formatFieldErrors,
  mapApiFieldErrors,
  validateConfirmPasswordValue,
  validateNicknameValue,
  validatePasswordValue,
  validatePhoneValue,
} from '@/auth/validation';
import { useAppToast } from '@/domain/portalTheme';
import { resolveSafeRedirect } from '@/router';
import { useAuthStore } from '@/stores/auth';
import { isApiRequestError } from '@/types/api';

const router = useRouter();
const route = useRoute();
const authStore = useAuthStore();
const toast = useAppToast();

const submitting = ref(false);
const errorBanner = ref('');
const errorSummaryRef = ref<HTMLElement | null>(null);

const form = reactive({
  phone: '',
  nickname: '',
  password: '',
  confirmPassword: '',
});

const fieldErrors = reactive({
  phone: '',
  nickname: '',
  password: '',
  confirmPassword: '',
});

const loginLocation = computed(() => ({
  name: 'login',
  query: typeof route.query.redirect === 'string' ? { redirect: route.query.redirect } : undefined,
}));

const summaryItems = computed(() => {
  const items: Array<{ id: string; message: string }> = [];
  if (fieldErrors.phone) items.push({ id: 'reg-phone', message: fieldErrors.phone });
  if (fieldErrors.nickname) items.push({ id: 'reg-nickname', message: fieldErrors.nickname });
  if (fieldErrors.password) items.push({ id: 'reg-password', message: fieldErrors.password });
  if (fieldErrors.confirmPassword) {
    items.push({ id: 'reg-confirm-password', message: fieldErrors.confirmPassword });
  }
  return items;
});

function validatePhone(): boolean {
  fieldErrors.phone = validatePhoneValue(form.phone, '请输入 11 位注册手机号');
  return !fieldErrors.phone;
}

function validateNickname(): boolean {
  fieldErrors.nickname = validateNicknameValue(form.nickname, false);
  return !fieldErrors.nickname;
}

function validatePassword(): boolean {
  fieldErrors.password = validatePasswordValue(form.password, '请设置登录密码');
  return !fieldErrors.password;
}

function validateConfirmPassword(): boolean {
  fieldErrors.confirmPassword = validateConfirmPasswordValue(form.password, form.confirmPassword);
  return !fieldErrors.confirmPassword;
}

function handlePhoneInput(value: string): void {
  form.phone = value.trim();
  errorBanner.value = '';
  if (fieldErrors.phone) validatePhone();
}

function handleNicknameInput(value: string): void {
  form.nickname = value;
  errorBanner.value = '';
  if (fieldErrors.nickname) validateNickname();
}

function handlePasswordInput(value: string): void {
  form.password = value;
  errorBanner.value = '';
  if (fieldErrors.password) validatePassword();
  // 修改密码时自动联动复验确认密码，根治旧版失同步缺陷
  if (form.confirmPassword || fieldErrors.confirmPassword) {
    validateConfirmPassword();
  }
}

function handleConfirmPasswordInput(value: string): void {
  form.confirmPassword = value;
  errorBanner.value = '';
  if (fieldErrors.confirmPassword) validateConfirmPassword();
}

function focusField(id: string): void {
  document.getElementById(id)?.focus();
}

async function handleSubmit(): Promise<void> {
  if (submitting.value) {
    return;
  }

  errorBanner.value = '';
  const phoneOk = validatePhone();
  const nicknameOk = validateNickname();
  const passwordOk = validatePassword();
  const confirmOk = validateConfirmPassword();

  if (!phoneOk || !nicknameOk || !passwordOk || !confirmOk) {
    await nextTick();
    if (summaryItems.value.length > 1) {
      errorSummaryRef.value?.focus();
    } else if (summaryItems.value[0]) {
      focusField(summaryItems.value[0].id);
    }
    return;
  }

  submitting.value = true;
  try {
    const trimmedNickname = form.nickname.trim();
    const profile = await authStore.register({
      phone: form.phone,
      password: form.password,
      nickname: trimmedNickname.length > 0 ? trimmedNickname : null,
    });
    toast.success(`账号已创建，欢迎加入星动场（${profile.nickname}）`);
    const target = resolveSafeRedirect(route.query.redirect);
    await router.replace(target);
  } catch (error) {
    if (isApiRequestError(error)) {
      const mapped = mapApiFieldErrors(error.details);
      if (mapped.phone) fieldErrors.phone = mapped.phone;
      if (mapped.nickname) fieldErrors.nickname = mapped.nickname;
      if (mapped.password) fieldErrors.password = mapped.password;
      const detailText = formatFieldErrors(error.details);
      errorBanner.value = detailText ? `${error.message}：${detailText}` : error.message;
    } else {
      errorBanner.value = '无法连接注册服务，请检查网络后重试';
    }
    await nextTick();
    errorSummaryRef.value?.focus();
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <AuthLayout heading="创建星动场账号" subheading="使用手机号注册并自动登录，查看城市场馆实时档期">
    <!-- Focusable Accessible Error Summary -->
    <div
      v-if="errorBanner || summaryItems.length > 1"
      ref="errorSummaryRef"
      tabindex="-1"
      class="mb-5 outline-none"
    >
      <AppInlineAlert
        tone="danger"
        :title="errorBanner || '请先修正以下表单项'"
        compact
      >
        <ul v-if="summaryItems.length > 1" class="mt-1.5 space-y-1 text-xs">
          <li v-for="item in summaryItems" :key="item.id">
            <button
              type="button"
              class="underline underline-offset-2 text-left hover:opacity-80"
              @click="focusField(item.id)"
            >
              {{ item.message }}
            </button>
          </li>
        </ul>
      </AppInlineAlert>
    </div>

    <form class="space-y-4" novalidate @submit.prevent="handleSubmit">
      <AppInput
        id="reg-phone"
        :model-value="form.phone"
        label="手机号"
        type="tel"
        placeholder="请输入 11 位中国大陆手机号"
        :maxlength="11"
        autocomplete="tel"
        numeric
        clearable
        required
        :error="fieldErrors.phone"
        :disabled="submitting"
        @update:model-value="handlePhoneInput"
        @blur="validatePhone"
      >
        <template #prefix>
          <Phone class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
        </template>
      </AppInput>

      <AppInput
        id="reg-nickname"
        :model-value="form.nickname"
        label="昵称（选填）"
        placeholder="留空将自动生成默认昵称"
        hint="2 至 32 位字符，仅支持字母、数字、下划线或连字符"
        :maxlength="32"
        clearable
        :error="fieldErrors.nickname"
        :disabled="submitting"
        @update:model-value="handleNicknameInput"
        @blur="validateNickname"
      >
        <template #prefix>
          <User class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
        </template>
      </AppInput>

      <AppInput
        id="reg-password"
        :model-value="form.password"
        label="设置密码"
        type="password"
        placeholder="请设置登录密码"
        hint="至少 8 个字符，且不超过 72 个 UTF-8 字节"
        autocomplete="new-password"
        required
        :error="fieldErrors.password"
        :disabled="submitting"
        @update:model-value="handlePasswordInput"
        @blur="validatePassword"
      >
        <template #prefix>
          <Lock class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
        </template>
      </AppInput>

      <AppInput
        id="reg-confirm-password"
        :model-value="form.confirmPassword"
        label="确认密码"
        type="password"
        placeholder="请再次输入相同密码"
        autocomplete="new-password"
        required
        :error="fieldErrors.confirmPassword"
        :disabled="submitting"
        @update:model-value="handleConfirmPasswordInput"
        @blur="validateConfirmPassword"
      >
        <template #prefix>
          <Lock class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
        </template>
      </AppInput>

      <div class="pt-2">
        <AppButton
          type="submit"
          variant="primary"
          size="lg"
          block
          :loading="submitting"
        >
          {{ submitting ? '正在创建账号' : '注册并登录' }}
        </AppButton>
      </div>
    </form>

    <div class="mt-6 flex items-center justify-center gap-2 border-t border-border-subtle pt-5 text-[13px] text-ink-secondary">
      <span>已有星动场账号？</span>
      <router-link
        :to="loginLocation"
        class="font-medium text-brand hover:underline underline-offset-4"
      >
        直接登录
      </router-link>
    </div>
  </AuthLayout>
</template>

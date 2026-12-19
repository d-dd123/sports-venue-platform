<script setup lang="ts">
import { computed, nextTick, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { Lock, Phone } from 'lucide-vue-next';
import { AppButton, AppInlineAlert, AppInput } from '@/components/ui';
import AuthLayout from '@/layouts/AuthLayout.vue';
import {
  formatFieldErrors,
  mapApiFieldErrors,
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
  password: '',
});

const fieldErrors = reactive({
  phone: '',
  password: '',
});

const registerLocation = computed(() => ({
  name: 'register',
  query: typeof route.query.redirect === 'string' ? { redirect: route.query.redirect } : undefined,
}));

const summaryItems = computed(() => {
  const items: Array<{ id: string; message: string }> = [];
  if (fieldErrors.phone) {
    items.push({ id: 'login-phone', message: fieldErrors.phone });
  }
  if (fieldErrors.password) {
    items.push({ id: 'login-password', message: fieldErrors.password });
  }
  return items;
});

function validatePhone(): boolean {
  fieldErrors.phone = validatePhoneValue(form.phone, '请输入登录手机号');
  return !fieldErrors.phone;
}

function validatePassword(): boolean {
  fieldErrors.password = validatePasswordValue(form.password, '请输入登录密码');
  return !fieldErrors.password;
}

function handlePhoneInput(value: string): void {
  form.phone = value.trim();
  errorBanner.value = '';
  if (fieldErrors.phone) {
    validatePhone();
  }
}

function handlePasswordInput(value: string): void {
  form.password = value;
  errorBanner.value = '';
  if (fieldErrors.password) {
    validatePassword();
  }
}

function focusField(id: string): void {
  const target = document.getElementById(id);
  target?.focus();
}

async function handleSubmit(): Promise<void> {
  // 在同步校验之前即执行并发提交锁，杜绝回车与点击双提交竞态
  if (submitting.value) {
    return;
  }

  errorBanner.value = '';
  const phoneOk = validatePhone();
  const passwordOk = validatePassword();

  if (!phoneOk || !passwordOk) {
    await nextTick();
    if (summaryItems.value.length > 1) {
      errorSummaryRef.value?.focus();
    } else if (!phoneOk) {
      focusField('login-phone');
    } else {
      focusField('login-password');
    }
    return;
  }

  submitting.value = true;
  try {
    const profile = await authStore.login({
      phone: form.phone,
      password: form.password,
    });
    toast.success(`欢迎回来，${profile.nickname}`);
    const target = resolveSafeRedirect(route.query.redirect);
    await router.replace(target);
  } catch (error) {
    if (isApiRequestError(error)) {
      const mapped = mapApiFieldErrors(error.details);
      if (mapped.phone) fieldErrors.phone = mapped.phone;
      if (mapped.password) fieldErrors.password = mapped.password;
      const detailText = formatFieldErrors(error.details);
      errorBanner.value = detailText ? `${error.message}：${detailText}` : error.message;
    } else {
      errorBanner.value = '无法连接登录服务，请检查网络后重试';
    }
    await nextTick();
    errorSummaryRef.value?.focus();
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <AuthLayout heading="登录星动场" subheading="使用注册手机号与密码进入您的账号">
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
        id="login-phone"
        :model-value="form.phone"
        label="手机号"
        type="tel"
        placeholder="请输入 11 位登录手机号"
        :maxlength="11"
        autocomplete="username"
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
        id="login-password"
        :model-value="form.password"
        label="登录密码"
        type="password"
        placeholder="请输入登录密码"
        autocomplete="current-password"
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

      <div class="pt-2">
        <AppButton
          type="submit"
          variant="primary"
          size="lg"
          block
          :loading="submitting"
        >
          {{ submitting ? '正在登录' : '登录' }}
        </AppButton>
      </div>
    </form>

    <div class="mt-6 flex items-center justify-center gap-2 border-t border-border-subtle pt-5 text-[13px] text-ink-secondary">
      <span>还没有星动场账号？</span>
      <router-link
        :to="registerLocation"
        class="font-medium text-brand hover:underline underline-offset-4"
      >
        立即注册
      </router-link>
    </div>
  </AuthLayout>
</template>

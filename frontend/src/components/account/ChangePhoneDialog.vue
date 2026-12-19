<script setup lang="ts">
import { reactive, ref, watch } from 'vue';
import {
  formatFieldErrors,
  mapApiFieldErrors,
  validatePasswordValue,
  validatePhoneValue,
} from '@/auth/validation';
import { AppButton, AppInlineAlert, AppInput, AppModal } from '@/components/ui';
import { useAuthStore } from '@/stores/auth';
import { isApiRequestError } from '@/types/api';
import type { UserProfile } from '@/types/auth';

const props = defineProps<{
  modelValue: boolean;
  currentPhone: string;
}>();

const emit = defineEmits<{
  'update:modelValue': [value: boolean];
  success: [result: { profile: UserProfile; phoneChanged: boolean; reloggedIn: boolean }];
}>();

const authStore = useAuthStore();

const submitting = ref(false);
const errorBanner = ref('');

const form = reactive({
  currentPassword: '',
  newPhone: '',
});

const fieldErrors = reactive({
  currentPassword: '',
  newPhone: '',
});

watch(
  () => props.modelValue,
  () => {
    form.currentPassword = '';
    form.newPhone = '';
    errorBanner.value = '';
    fieldErrors.currentPassword = '';
    fieldErrors.newPhone = '';
  },
);

function validateCurrentPassword(): boolean {
  fieldErrors.currentPassword = validatePasswordValue(form.currentPassword, '请输入当前密码');
  return !fieldErrors.currentPassword;
}

function validateNewPhone(): boolean {
  fieldErrors.newPhone = validatePhoneValue(form.newPhone, '请输入 11 位新手机号');
  return !fieldErrors.newPhone;
}

function handleClose(): void {
  if (submitting.value) return;
  emit('update:modelValue', false);
}

async function handleSubmit(): Promise<void> {
  if (submitting.value) return;
  errorBanner.value = '';
  const ok1 = validateCurrentPassword();
  const ok2 = validateNewPhone();
  if (!ok1 || !ok2) return;

  submitting.value = true;
  try {
    const result = await authStore.changePhone({
      currentPassword: form.currentPassword,
      newPhone: form.newPhone.trim(),
    });
    form.currentPassword = '';
    emit('success', result);
    emit('update:modelValue', false);
  } catch (error) {
    if (isApiRequestError(error)) {
      const mapped = mapApiFieldErrors(error.details);
      if (mapped.currentPassword) fieldErrors.currentPassword = mapped.currentPassword;
      if (mapped.newPhone) fieldErrors.newPhone = mapped.newPhone;
      const detailText = formatFieldErrors(error.details);
      errorBanner.value = detailText ? `${error.message}：${detailText}` : error.message;
    } else {
      errorBanner.value = '更换手机号失败，请稍后重试';
    }
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <AppModal
    :open="modelValue"
    title="更换登录手机号"
    subtitle="需要验证当前登录密码以确认账号归属。"
    width="md"
    :busy="submitting"
    @update:open="(val) => emit('update:modelValue', val)"
  >
    <div class="space-y-4">
      <AppInlineAlert
        tone="warning"
        title="安全提示"
        description="更换为新手机号后，其他已登录设备的会话将立即失效；当前设备会自动尝试使用新手机号重新建立会话。"
        compact
      />

      <AppInlineAlert v-if="errorBanner" tone="danger" :title="errorBanner" compact />

      <div class="flex items-center justify-between rounded-control border border-border-subtle bg-surface-subtle px-3.5 py-2.5 text-xs">
        <span class="text-ink-muted">当前绑定手机号</span>
        <span class="font-semibold text-ink num-tabular">{{ currentPhone }}</span>
      </div>

      <form class="space-y-4" novalidate @submit.prevent="handleSubmit">
        <AppInput
          :model-value="form.currentPassword"
          label="当前密码"
          type="password"
          placeholder="请输入当前登录密码进行身份验证"
          autocomplete="current-password"
          required
          :error="fieldErrors.currentPassword"
          :disabled="submitting"
          @update:model-value="(v) => { form.currentPassword = v; if (fieldErrors.currentPassword) validateCurrentPassword(); }"
          @blur="validateCurrentPassword"
        />

        <AppInput
          :model-value="form.newPhone"
          label="新手机号"
          type="tel"
          placeholder="请输入 11 位中国大陆手机号"
          :maxlength="11"
          numeric
          required
          clearable
          :error="fieldErrors.newPhone"
          :disabled="submitting"
          @update:model-value="(v) => { form.newPhone = v.trim(); if (fieldErrors.newPhone) validateNewPhone(); }"
          @blur="validateNewPhone"
        />
      </form>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <AppButton variant="secondary" :disabled="submitting" @click="handleClose">取消</AppButton>
        <AppButton variant="primary" :loading="submitting" @click="handleSubmit">
          确认更换
        </AppButton>
      </div>
    </template>
  </AppModal>
</template>

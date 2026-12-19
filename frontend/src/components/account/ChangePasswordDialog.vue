<script setup lang="ts">
import { reactive, ref, watch } from 'vue';
import {
  formatFieldErrors,
  mapApiFieldErrors,
  validateConfirmPasswordValue,
  validatePasswordValue,
} from '@/auth/validation';
import { AppButton, AppInlineAlert, AppInput, AppModal } from '@/components/ui';
import { useAuthStore } from '@/stores/auth';
import { isApiRequestError } from '@/types/api';

const props = defineProps<{
  modelValue: boolean;
}>();

const emit = defineEmits<{
  'update:modelValue': [value: boolean];
  success: [];
}>();

const authStore = useAuthStore();

const submitting = ref(false);
const errorBanner = ref('');

const form = reactive({
  currentPassword: '',
  newPassword: '',
  confirmPassword: '',
});

const fieldErrors = reactive({
  currentPassword: '',
  newPassword: '',
  confirmPassword: '',
});

function clearAll(): void {
  form.currentPassword = '';
  form.newPassword = '';
  form.confirmPassword = '';
  errorBanner.value = '';
  fieldErrors.currentPassword = '';
  fieldErrors.newPassword = '';
  fieldErrors.confirmPassword = '';
}

watch(
  () => props.modelValue,
  () => {
    clearAll();
  },
);

function validateCurrentPassword(): boolean {
  fieldErrors.currentPassword = validatePasswordValue(form.currentPassword, '请输入当前密码');
  return !fieldErrors.currentPassword;
}

function validateNewPassword(): boolean {
  const baseErr = validatePasswordValue(form.newPassword, '请输入新密码');
  if (baseErr) {
    fieldErrors.newPassword = baseErr;
    return false;
  }
  if (form.currentPassword && form.newPassword === form.currentPassword) {
    fieldErrors.newPassword = '新密码不能与当前密码相同';
    return false;
  }
  fieldErrors.newPassword = '';
  return true;
}

function validateConfirmPassword(): boolean {
  fieldErrors.confirmPassword = validateConfirmPasswordValue(
    form.newPassword,
    form.confirmPassword,
  );
  return !fieldErrors.confirmPassword;
}

function handleCurrentPasswordInput(value: string): void {
  form.currentPassword = value;
  errorBanner.value = '';
  if (fieldErrors.currentPassword) validateCurrentPassword();
  if (form.newPassword || fieldErrors.newPassword) validateNewPassword();
}

function handleNewPasswordInput(value: string): void {
  form.newPassword = value;
  errorBanner.value = '';
  if (fieldErrors.newPassword) validateNewPassword();
  if (form.confirmPassword || fieldErrors.confirmPassword) validateConfirmPassword();
}

function handleConfirmPasswordInput(value: string): void {
  form.confirmPassword = value;
  errorBanner.value = '';
  if (fieldErrors.confirmPassword) validateConfirmPassword();
}

function handleClose(): void {
  if (submitting.value) return;
  emit('update:modelValue', false);
}

async function handleSubmit(): Promise<void> {
  if (submitting.value) return;
  errorBanner.value = '';
  const ok1 = validateCurrentPassword();
  const ok2 = validateNewPassword();
  const ok3 = validateConfirmPassword();
  if (!ok1 || !ok2 || !ok3) return;

  submitting.value = true;
  try {
    await authStore.changePassword({
      currentPassword: form.currentPassword,
      newPassword: form.newPassword,
    });
    clearAll();
    emit('success');
    emit('update:modelValue', false);
  } catch (error) {
    if (isApiRequestError(error)) {
      const mapped = mapApiFieldErrors(error.details);
      if (mapped.currentPassword) fieldErrors.currentPassword = mapped.currentPassword;
      if (mapped.newPassword) fieldErrors.newPassword = mapped.newPassword;
      const detailText = formatFieldErrors(error.details);
      errorBanner.value = detailText ? `${error.message}：${detailText}` : error.message;
    } else {
      errorBanner.value = '修改密码失败，请稍后重试';
    }
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <AppModal
    :open="modelValue"
    title="修改登录密码"
    subtitle="定期更换强密码以保障个人预约与资金安全。"
    width="md"
    :busy="submitting"
    @update:open="(val) => emit('update:modelValue', val)"
  >
    <div class="space-y-4">
      <AppInlineAlert
        tone="warning"
        title="全端会话失效提醒"
        description="修改密码成功后，当前设备及其他已登录设备的会话将立即失效，需要使用新密码重新登录。"
        compact
      />

      <AppInlineAlert v-if="errorBanner" tone="danger" :title="errorBanner" compact />

      <form class="space-y-4" novalidate @submit.prevent="handleSubmit">
        <AppInput
          :model-value="form.currentPassword"
          label="当前密码"
          type="password"
          placeholder="请输入当前登录密码"
          autocomplete="current-password"
          required
          :error="fieldErrors.currentPassword"
          :disabled="submitting"
          @update:model-value="handleCurrentPasswordInput"
          @blur="validateCurrentPassword"
        />

        <AppInput
          :model-value="form.newPassword"
          label="新密码"
          type="password"
          placeholder="请输入新密码"
          hint="至少 8 个字符，且不超过 72 个 UTF-8 字节，不能与当前密码相同"
          autocomplete="new-password"
          required
          :error="fieldErrors.newPassword"
          :disabled="submitting"
          @update:model-value="handleNewPasswordInput"
          @blur="validateNewPassword"
        />

        <AppInput
          :model-value="form.confirmPassword"
          label="确认新密码"
          type="password"
          placeholder="请再次输入新密码"
          autocomplete="new-password"
          required
          :error="fieldErrors.confirmPassword"
          :disabled="submitting"
          @update:model-value="handleConfirmPasswordInput"
          @blur="validateConfirmPassword"
        />
      </form>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <AppButton variant="secondary" :disabled="submitting" @click="handleClose">取消</AppButton>
        <AppButton variant="primary" :loading="submitting" @click="handleSubmit">
          确认修改密码
        </AppButton>
      </div>
    </template>
  </AppModal>
</template>

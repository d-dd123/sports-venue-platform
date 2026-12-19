<script setup lang="ts">
import { reactive, ref, watch } from 'vue';
import {
  formatFieldErrors,
  mapApiFieldErrors,
  validateNicknameValue,
} from '@/auth/validation';
import { AppButton, AppInlineAlert, AppInput, AppModal } from '@/components/ui';
import { useAuthStore } from '@/stores/auth';
import { isApiRequestError } from '@/types/api';
import type { UserProfile } from '@/types/auth';

const props = defineProps<{
  modelValue: boolean;
  currentNickname: string;
}>();

const emit = defineEmits<{
  'update:modelValue': [value: boolean];
  success: [profile: UserProfile];
}>();

const authStore = useAuthStore();

const submitting = ref(false);
const errorBanner = ref('');

const form = reactive({
  nickname: '',
});

const fieldErrors = reactive({
  nickname: '',
});

watch(
  () => props.modelValue,
  (visible) => {
    errorBanner.value = '';
    fieldErrors.nickname = '';
    if (visible) {
      form.nickname = props.currentNickname;
    }
  },
);

function validateNickname(): boolean {
  fieldErrors.nickname = validateNicknameValue(form.nickname, true);
  return !fieldErrors.nickname;
}

function handleClose(): void {
  if (submitting.value) return;
  emit('update:modelValue', false);
}

async function handleSubmit(): Promise<void> {
  if (submitting.value) return;
  errorBanner.value = '';
  if (!validateNickname()) return;

  submitting.value = true;
  try {
    const profile = await authStore.updateNickname({
      nickname: form.nickname.trim(),
    });
    emit('success', profile);
    emit('update:modelValue', false);
  } catch (error) {
    if (isApiRequestError(error)) {
      const mapped = mapApiFieldErrors(error.details);
      if (mapped.nickname) fieldErrors.nickname = mapped.nickname;
      const detailText = formatFieldErrors(error.details);
      errorBanner.value = detailText ? `${error.message}：${detailText}` : error.message;
    } else {
      errorBanner.value = '修改昵称失败，请稍后重试';
    }
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <AppModal
    :open="modelValue"
    title="修改用户昵称"
    subtitle="修改昵称不影响当前登录会话，立即在全站同步显示。"
    width="sm"
    :busy="submitting"
    @update:open="(val) => emit('update:modelValue', val)"
  >
    <div class="space-y-4">
      <AppInlineAlert v-if="errorBanner" tone="danger" :title="errorBanner" compact />

      <form novalidate @submit.prevent="handleSubmit">
        <AppInput
          :model-value="form.nickname"
          label="新昵称"
          placeholder="请输入新的用户昵称"
          hint="2 至 32 个字符，支持字母、数字、下划线或连字符"
          :maxlength="32"
          required
          clearable
          :error="fieldErrors.nickname"
          :disabled="submitting"
          @update:model-value="(v) => { form.nickname = v; if (fieldErrors.nickname) validateNickname(); }"
          @blur="validateNickname"
        />
      </form>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2.5">
        <AppButton variant="secondary" :disabled="submitting" @click="handleClose">取消</AppButton>
        <AppButton variant="primary" :loading="submitting" @click="handleSubmit">
          保存修改
        </AppButton>
      </div>
    </template>
  </AppModal>
</template>

<script setup lang="ts">
import { nextTick, reactive, ref, watch } from 'vue';
import type { FormInstance, FormRules } from 'element-plus';
import {
  countCodePoints,
  currentPasswordRules,
  formatFieldErrors,
  getUtf8ByteLength,
} from '@/auth/validation';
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

const formRef = ref<FormInstance>();
const submitting = ref(false);
const errorBanner = ref('');

const form = reactive({
  currentPassword: '',
  newPassword: '',
  confirmPassword: '',
});

const rules: FormRules<typeof form> = {
  currentPassword: currentPasswordRules,
  newPassword: [
    {
      required: true,
      validator: (_rule, value: string, callback) => {
        const raw = value ?? '';
        if (!raw) {
          callback(new Error('请输入新密码'));
          return;
        }
        if (countCodePoints(raw) < 8) {
          callback(new Error('新密码至少需要 8 个字符'));
          return;
        }
        if (getUtf8ByteLength(raw) > 72) {
          callback(new Error('新密码不能超过 72 个 UTF-8 字节'));
          return;
        }
        if (form.currentPassword && raw === form.currentPassword) {
          callback(new Error('新密码不能与当前密码相同'));
          return;
        }
        callback();
      },
      trigger: ['blur', 'change'],
    },
  ],
  confirmPassword: [
    {
      required: true,
      validator: (_rule, value: string, callback) => {
        const raw = value ?? '';
        if (!raw) {
          callback(new Error('请再次输入新密码'));
          return;
        }
        if (raw !== form.newPassword) {
          callback(new Error('两次输入的新密码不一致'));
          return;
        }
        callback();
      },
      trigger: ['blur', 'change'],
    },
  ],
};

function clearPasswords(): void {
  form.currentPassword = '';
  form.newPassword = '';
  form.confirmPassword = '';
}

watch(
  () => props.modelValue,
  async (visible) => {
    clearPasswords();
    errorBanner.value = '';
    if (!visible) {
      return;
    }
    await nextTick();
    formRef.value?.clearValidate();
  },
);

watch(
  () => form.currentPassword,
  () => {
    if (form.newPassword) {
      formRef.value?.validateField('newPassword').catch(() => undefined);
    }
  },
);

watch(
  () => form.newPassword,
  () => {
    if (form.confirmPassword) {
      formRef.value?.validateField('confirmPassword').catch(() => undefined);
    }
  },
);

function handleClose(): void {
  if (submitting.value) {
    return;
  }
  emit('update:modelValue', false);
}

async function handleSubmit(): Promise<void> {
  if (submitting.value || !formRef.value) {
    return;
  }

  errorBanner.value = '';
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) {
    return;
  }

  submitting.value = true;
  try {
    await authStore.changePassword({
      currentPassword: form.currentPassword,
      newPassword: form.newPassword,
    });
    clearPasswords();
    emit('success');
    emit('update:modelValue', false);
  } catch (error) {
    if (isApiRequestError(error)) {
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
  <el-dialog
    :model-value="modelValue"
    title="修改登录密码"
    width="460px"
    :close-on-click-modal="false"
    :close-on-press-escape="!submitting"
    :show-close="!submitting"
    destroy-on-close
    @update:model-value="(val: boolean) => emit('update:modelValue', val)"
  >
    <el-alert
      title="修改登录密码成功后，当前及其他设备的登录状态将立即失效，需要使用新密码重新登录。"
      type="warning"
      show-icon
      :closable="false"
      class="dialog-alert"
    />

    <el-alert
      v-if="errorBanner"
      :title="errorBanner"
      type="error"
      show-icon
      :closable="false"
      class="dialog-alert"
    />

    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      require-asterisk-position="right"
      @submit.prevent="handleSubmit"
    >
      <el-form-item label="当前密码" prop="currentPassword">
        <el-input
          v-model="form.currentPassword"
          type="password"
          placeholder="请输入当前登录密码"
          show-password
          autocomplete="current-password"
        />
      </el-form-item>

      <el-form-item label="新密码" prop="newPassword">
        <el-input
          v-model="form.newPassword"
          type="password"
          placeholder="请输入新密码（至少 8 个字符，不超过 72 字节）"
          show-password
          autocomplete="new-password"
        />
      </el-form-item>

      <el-form-item label="确认新密码" prop="confirmPassword">
        <el-input
          v-model="form.confirmPassword"
          type="password"
          placeholder="请再次输入新密码"
          show-password
          autocomplete="new-password"
        />
      </el-form-item>
    </el-form>

    <template #footer>
      <div class="dialog-footer">
        <el-button :disabled="submitting" @click="handleClose">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">
          确认修改
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.dialog-alert {
  margin-bottom: 16px;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
</style>

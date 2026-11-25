<script setup lang="ts">
import { nextTick, reactive, ref, watch } from 'vue';
import type { FormInstance, FormRules } from 'element-plus';
import {
  currentPasswordRules,
  formatFieldErrors,
  phoneRules,
} from '@/auth/validation';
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

const formRef = ref<FormInstance>();
const submitting = ref(false);
const errorBanner = ref('');

const form = reactive({
  currentPassword: '',
  newPhone: '',
});

const rules: FormRules<typeof form> = {
  currentPassword: currentPasswordRules,
  newPhone: phoneRules,
};

watch(
  () => props.modelValue,
  async (visible) => {
    if (!visible) {
      form.currentPassword = '';
      errorBanner.value = '';
      return;
    }
    form.currentPassword = '';
    form.newPhone = '';
    errorBanner.value = '';
    await nextTick();
    formRef.value?.clearValidate();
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
    const result = await authStore.changePhone({
      currentPassword: form.currentPassword,
      newPhone: form.newPhone,
    });
    form.currentPassword = '';
    emit('success', result);
    emit('update:modelValue', false);
  } catch (error) {
    if (isApiRequestError(error)) {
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
  <el-dialog
    :model-value="modelValue"
    title="更换登录手机号"
    width="460px"
    :close-on-click-modal="false"
    :close-on-press-escape="!submitting"
    :show-close="!submitting"
    destroy-on-close
    @update:model-value="(val: boolean) => emit('update:modelValue', val)"
  >
    <el-alert
      title="更换登录手机号成功后，其他设备的登录状态将立即失效，当前设备将自动使用新手机号重新登录。"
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
      <el-form-item label="当前绑定手机号">
        <span class="current-phone mono-text">{{ currentPhone }}</span>
      </el-form-item>

      <el-form-item label="当前密码" prop="currentPassword">
        <el-input
          v-model="form.currentPassword"
          type="password"
          placeholder="请输入当前登录密码进行验证"
          show-password
          autocomplete="current-password"
        />
      </el-form-item>

      <el-form-item label="新手机号" prop="newPhone">
        <el-input
          v-model.trim="form.newPhone"
          placeholder="请输入 11 位中国大陆手机号"
          maxlength="11"
          inputmode="numeric"
          clearable
        />
      </el-form-item>
    </el-form>

    <template #footer>
      <div class="dialog-footer">
        <el-button :disabled="submitting" @click="handleClose">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">
          确认更换
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.dialog-alert {
  margin-bottom: 16px;
}

.current-phone {
  font-size: 14px;
  font-weight: 500;
  color: var(--svp-text-primary);
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
</style>

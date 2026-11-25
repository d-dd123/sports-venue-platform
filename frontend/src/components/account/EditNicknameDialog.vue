<script setup lang="ts">
import { nextTick, reactive, ref, watch } from 'vue';
import type { FormInstance, FormRules } from 'element-plus';
import { formatFieldErrors, requiredNicknameRules } from '@/auth/validation';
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

const formRef = ref<FormInstance>();
const submitting = ref(false);
const errorBanner = ref('');

const form = reactive({
  nickname: '',
});

const rules: FormRules<typeof form> = {
  nickname: requiredNicknameRules,
};

watch(
  () => props.modelValue,
  async (visible) => {
    if (!visible) {
      errorBanner.value = '';
      return;
    }
    form.nickname = props.currentNickname;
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
    const profile = await authStore.updateNickname({
      nickname: form.nickname,
    });
    emit('success', profile);
    emit('update:modelValue', false);
  } catch (error) {
    if (isApiRequestError(error)) {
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
  <el-dialog
    :model-value="modelValue"
    title="修改用户昵称"
    width="440px"
    :close-on-click-modal="false"
    :close-on-press-escape="!submitting"
    :show-close="!submitting"
    destroy-on-close
    @update:model-value="(val: boolean) => emit('update:modelValue', val)"
  >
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
      <el-form-item label="用户昵称" prop="nickname">
        <el-input
          v-model.trim="form.nickname"
          placeholder="请输入新的昵称"
          maxlength="32"
          show-word-limit
          clearable
        />
        <div class="field-hint">
          2–32 个字符，支持中英文、数字、下划线和连字符
        </div>
      </el-form-item>
    </el-form>

    <template #footer>
      <div class="dialog-footer">
        <el-button :disabled="submitting" @click="handleClose">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">
          保存修改
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.dialog-alert {
  margin-bottom: 16px;
}

.field-hint {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.45;
  color: var(--svp-text-muted);
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
</style>

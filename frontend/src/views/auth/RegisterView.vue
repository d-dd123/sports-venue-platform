<script setup lang="ts">
import { reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage, type FormInstance, type FormItemRule, type FormRules } from 'element-plus';
import { Lock, Phone, User } from '@element-plus/icons-vue';
import AuthLayout from '@/layouts/AuthLayout.vue';
import {
  formatFieldErrors,
  optionalNicknameRules,
  passwordRules,
  phoneRules,
} from '@/auth/validation';
import { useAuthStore } from '@/stores/auth';
import { isApiRequestError } from '@/types/api';

const router = useRouter();
const authStore = useAuthStore();

const formRef = ref<FormInstance>();
const submitting = ref(false);
const errorBanner = ref('');

const form = reactive({
  phone: '',
  password: '',
  confirmPassword: '',
  nickname: '',
});

const confirmPasswordRules: FormItemRule[] = [
  {
    required: true,
    validator: (_rule, value: string, callback) => {
      if (!value) {
        callback(new Error('请再次输入密码以确认'));
        return;
      }
      if (value !== form.password) {
        callback(new Error('两次输入的密码不一致'));
        return;
      }
      callback();
    },
    trigger: ['blur', 'change'],
  },
];

const rules: FormRules<typeof form> = {
  phone: phoneRules,
  password: passwordRules,
  confirmPassword: confirmPasswordRules,
  nickname: optionalNicknameRules,
};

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
    const trimmedNickname = form.nickname.trim();
    const profile = await authStore.register({
      phone: form.phone,
      password: form.password,
      nickname: trimmedNickname.length > 0 ? trimmedNickname : null,
    });
    ElMessage.success(`注册成功，已自动登录（${profile.nickname}）`);
    await router.replace({ name: 'dashboard' });
  } catch (error) {
    if (isApiRequestError(error)) {
      const detailText = formatFieldErrors(error.details);
      errorBanner.value = detailText ? `${error.message}：${detailText}` : error.message;
    } else {
      errorBanner.value = '注册请求失败，请稍后重试';
    }
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <AuthLayout
    heading="注册普通用户"
    subheading="注册后将自动签发登录凭据并进入系统工作台"
  >
    <el-alert
      v-if="errorBanner"
      :title="errorBanner"
      type="error"
      show-icon
      :closable="false"
      class="form-alert"
    />

    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      size="large"
      require-asterisk-position="right"
      @submit.prevent="handleSubmit"
    >
      <el-form-item label="手机号" prop="phone">
        <el-input
          v-model.trim="form.phone"
          placeholder="11 位中国大陆手机号"
          maxlength="11"
          autocomplete="tel"
          clearable
          :prefix-icon="Phone"
        />
      </el-form-item>

      <el-form-item label="用户昵称（选填）" prop="nickname">
        <el-input
          v-model.trim="form.nickname"
          placeholder="留空则由系统自动生成默认昵称"
          maxlength="32"
          clearable
          :prefix-icon="User"
        />
      </el-form-item>

      <el-form-item label="设置密码" prop="password">
        <el-input
          v-model="form.password"
          type="password"
          placeholder="至少 8 位字符，不超过 72 个 UTF-8 字节"
          show-password
          autocomplete="new-password"
          :prefix-icon="Lock"
        />
      </el-form-item>

      <el-form-item label="确认密码" prop="confirmPassword">
        <el-input
          v-model="form.confirmPassword"
          type="password"
          placeholder="请再次输入密码"
          show-password
          autocomplete="new-password"
          :prefix-icon="Lock"
          @keyup.enter="handleSubmit"
        />
      </el-form-item>

      <el-form-item class="submit-item">
        <el-button
          type="primary"
          native-type="submit"
          :loading="submitting"
          class="submit-btn"
        >
          {{ submitting ? '正在创建账号...' : '完成注册并登录' }}
        </el-button>
      </el-form-item>
    </el-form>

    <div class="auth-switch">
      <span>已有平台账号？</span>
      <router-link :to="{ name: 'login' }" class="switch-link">返回登录</router-link>
    </div>
  </AuthLayout>
</template>

<style scoped>
.form-alert {
  margin-bottom: 18px;
}

.submit-item {
  margin-top: 8px;
  margin-bottom: 0;
}

.submit-btn {
  width: 100%;
  height: 42px;
  font-size: 14px;
}

.auth-switch {
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px solid var(--svp-border);
  text-align: center;
  font-size: 13px;
  color: var(--svp-text-secondary);
}

.switch-link {
  margin-left: 6px;
  font-weight: 500;
}
</style>

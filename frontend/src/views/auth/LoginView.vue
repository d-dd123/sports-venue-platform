<script setup lang="ts">
import { reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { Lock, Phone } from '@element-plus/icons-vue';
import AuthLayout from '@/layouts/AuthLayout.vue';
import { formatFieldErrors, passwordRules, phoneRules } from '@/auth/validation';
import { resolveSafeRedirect } from '@/router';
import { useAuthStore } from '@/stores/auth';
import { isApiRequestError } from '@/types/api';

const router = useRouter();
const route = useRoute();
const authStore = useAuthStore();

const formRef = ref<FormInstance>();
const submitting = ref(false);
const errorBanner = ref('');

const form = reactive({
  phone: '',
  password: '',
});

const rules: FormRules<typeof form> = {
  phone: phoneRules,
  password: passwordRules,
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
    const profile = await authStore.login({
      phone: form.phone,
      password: form.password,
    });
    ElMessage.success(`欢迎回来，${profile.nickname}`);
    const target = resolveSafeRedirect(route.query.redirect);
    await router.replace(target);
  } catch (error) {
    if (isApiRequestError(error)) {
      const detailText = formatFieldErrors(error.details);
      errorBanner.value = detailText ? `${error.message}：${detailText}` : error.message;
    } else {
      errorBanner.value = '登录请求失败，请稍后重试';
    }
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <AuthLayout
    heading="账号登录"
    subheading="使用已注册的中国大陆 11 位手机号与密码登录系统"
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
      <el-form-item label="登录手机号" prop="phone">
        <el-input
          v-model.trim="form.phone"
          placeholder="请输入 11 位手机号"
          maxlength="11"
          autocomplete="username"
          clearable
          :prefix-icon="Phone"
        />
      </el-form-item>

      <el-form-item label="登录密码" prop="password">
        <el-input
          v-model="form.password"
          type="password"
          placeholder="至少 8 位字符"
          show-password
          autocomplete="current-password"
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
          {{ submitting ? '正在验证身份...' : '登录系统' }}
        </el-button>
      </el-form-item>
    </el-form>

    <div class="auth-switch">
      <span>还没有平台账号？</span>
      <router-link :to="{ name: 'register' }" class="switch-link">立即注册普通用户</router-link>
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

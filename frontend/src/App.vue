<script setup lang="ts">
import { computed, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ServerCrash } from 'lucide-vue-next';
import { AppButton } from '@/components/ui';
import BrandMarkV2 from '@/components/v2/BrandMarkV2.vue';
import { useAuthStore } from '@/stores/auth';
import { useMerchantStore } from '@/stores/merchant';
import { isApiRequestError } from '@/types/api';

const route = useRoute();
const router = useRouter();
const authStore = useAuthStore();
const merchantStore = useMerchantStore();

const retrying = ref(false);

const showBootstrapRecovery = computed(() => {
  if (!authStore.bootstrapError) return false;
  if (authStore.user) return false;
  return route.name !== 'login' && route.name !== 'register';
});

async function handleRetryBootstrap(): Promise<void> {
  if (retrying.value) return;
  retrying.value = true;
  try {
    await authStore.fetchCurrentUser();
  } catch (error) {
    if (isApiRequestError(error) && error.status === 401) {
      authStore.clearAuthState();
      merchantStore.reset();
      await router.replace({ name: 'login', query: { redirect: route.fullPath } });
    } else if (isApiRequestError(error)) {
      authStore.bootstrapError = error.message;
    } else {
      authStore.bootstrapError = '认证服务仍不可达，请稍后再试';
    }
  } finally {
    retrying.value = false;
  }
}

async function handleClearAndRelogin(): Promise<void> {
  authStore.clearAuthState();
  merchantStore.reset();
  await router.replace({ name: 'login' });
}
</script>

<template>
  <div
    v-if="showBootstrapRecovery"
    class="ui-v2 ui-v2-pc-shell min-h-screen flex flex-col bg-surface-subtle text-ink"
    data-portal="consumer"
  >
    <header class="h-16 border-b border-border-subtle bg-surface shrink-0">
      <div class="mx-auto flex h-full max-w-[1280px] items-center justify-between px-8">
        <BrandMarkV2 />
        <span class="text-xs font-medium text-ink-muted">认证服务连接异常</span>
      </div>
    </header>

    <main class="mx-auto flex w-full max-w-[1280px] flex-1 items-center justify-center px-8 py-16">
      <section class="w-full max-w-[520px] rounded-overlay border border-border-subtle bg-surface p-8">
        <div class="flex items-center gap-3">
          <div class="flex h-11 w-11 shrink-0 items-center justify-center rounded-card border border-status-warning-border bg-status-warning-bg text-status-warning-text">
            <ServerCrash class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
          </div>
          <div>
            <div class="text-xs font-semibold text-status-warning-text">服务暂不可用</div>
            <h1 class="mt-0.5 text-[22px] font-semibold tracking-[-0.015em] text-ink">
              暂时无法同步您的登录资料
            </h1>
          </div>
        </div>

        <p class="mt-4 text-sm leading-relaxed text-ink-secondary">
          您的本地登录凭据尚未失效。系统在恢复账号资料时遇到后端服务不可用或网络中断，请稍后重试连接。
        </p>

        <div class="mt-4 rounded-card border border-status-warning-border bg-status-warning-bg px-4 py-3 text-xs text-status-warning-text">
          {{ authStore.bootstrapError }}
        </div>

        <div class="mt-6 flex items-center gap-3">
          <AppButton
            variant="primary"
            size="md"
            :loading="retrying"
            @click="handleRetryBootstrap"
          >
            重试连接
          </AppButton>
          <AppButton
            variant="secondary"
            size="md"
            :disabled="retrying"
            @click="handleClearAndRelogin"
          >
            清除本地会话并重新登录
          </AppButton>
        </div>
      </section>
    </main>
  </div>

  <router-view v-else />
</template>

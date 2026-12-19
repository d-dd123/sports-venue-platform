<script setup lang="ts">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { Compass } from 'lucide-vue-next';
import { AppButton } from '@/components/ui';
import BrandMarkV2 from '@/components/v2/BrandMarkV2.vue';
import { providePortalTheme } from '@/domain/portalTheme';
import { useAuthStore } from '@/stores/auth';

providePortalTheme('consumer');

const route = useRoute();
const router = useRouter();
const authStore = useAuthStore();

const currentPath = computed(() => {
  if (typeof route.query.from === 'string' && route.query.from.trim()) {
    return route.query.from.trim();
  }
  return route.fullPath;
});

function goHome(): void {
  void router.replace(authStore.isAuthenticated ? '/dashboard' : '/login');
}

function goBack(): void {
  if (window.history.length > 1) {
    router.back();
  } else {
    goHome();
  }
}
</script>

<template>
  <div
    class="ui-v2 ui-v2-pc-shell min-h-screen flex flex-col bg-surface-subtle text-ink"
    data-portal="consumer"
  >
    <header class="h-16 border-b border-border-subtle bg-surface shrink-0">
      <div class="mx-auto flex h-full max-w-[1280px] items-center justify-between px-8">
        <button type="button" class="flex items-center" @click="goHome">
          <BrandMarkV2 />
        </button>
        <span class="text-xs font-medium text-ink-muted">页面未找到</span>
      </div>
    </header>

    <main class="mx-auto flex w-full max-w-[1280px] flex-1 items-center justify-center px-8 py-16">
      <section class="w-full max-w-[520px] rounded-overlay border border-border-subtle bg-surface p-8">
        <div class="flex items-center gap-3">
          <div class="flex h-11 w-11 shrink-0 items-center justify-center rounded-card border border-border-default bg-surface-subtle text-ink-secondary">
            <Compass class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
          </div>
          <div>
            <div class="text-xs font-semibold text-ink-muted num-tabular">HTTP 404</div>
            <h1 class="mt-0.5 text-[22px] font-semibold tracking-[-0.015em] text-ink">
              访问的页面不存在
            </h1>
          </div>
        </div>

        <p class="mt-4 text-sm leading-relaxed text-ink-secondary">
          链接可能已失效或地址拼写有误。请核对路径，或直接返回主页继续浏览场馆与订单。
        </p>

        <div class="mt-5 rounded-card border border-border-subtle bg-surface-subtle px-4 py-3 text-xs">
          <div class="flex items-center justify-between gap-3">
            <span class="text-ink-muted shrink-0">当前地址</span>
            <span class="font-mono-code text-ink truncate" :title="currentPath">{{ currentPath }}</span>
          </div>
        </div>

        <div class="mt-6 flex items-center gap-3">
          <AppButton variant="primary" size="md" @click="goHome">
            {{ authStore.isAuthenticated ? '返回消费端首页' : '前往登录' }}
          </AppButton>
          <AppButton variant="secondary" size="md" @click="goBack">
            返回上一页
          </AppButton>
        </div>
      </section>
    </main>
  </div>
</template>

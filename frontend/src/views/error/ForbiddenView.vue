<script setup lang="ts">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ShieldAlert } from 'lucide-vue-next';
import { AppButton, StatusBadge } from '@/components/ui';
import BrandMarkV2 from '@/components/v2/BrandMarkV2.vue';
import { providePortalTheme } from '@/domain/portalTheme';
import { ROLE_CODE_SPEC } from '@/domain/statusRegistry';
import { useAuthStore } from '@/stores/auth';

providePortalTheme('consumer');

const route = useRoute();
const router = useRouter();
const authStore = useAuthStore();

const attemptedPath = computed(() =>
  typeof route.query.from === 'string' && route.query.from.trim() ? route.query.from.trim() : '',
);
const roles = computed(() => authStore.user?.roles ?? []);
const hasMerchant = computed(() => authStore.hasRole(['MERCHANT']));
const hasAdmin = computed(() => authStore.hasRole(['PLATFORM_ADMIN']));

function goHome(): void {
  void router.replace(authStore.isAuthenticated ? '/dashboard' : '/login');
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
        <span class="text-xs font-medium text-ink-muted">访问权限受限</span>
      </div>
    </header>

    <main class="mx-auto flex w-full max-w-[1280px] flex-1 items-center justify-center px-8 py-16">
      <section class="w-full max-w-[520px] rounded-overlay border border-border-subtle bg-surface p-8">
        <div class="flex items-center gap-3">
          <div class="flex h-11 w-11 shrink-0 items-center justify-center rounded-card border border-status-danger-border bg-status-danger-bg text-status-danger-text">
            <ShieldAlert class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
          </div>
          <div>
            <div class="text-xs font-semibold text-status-danger-text num-tabular">HTTP 403</div>
            <h1 class="mt-0.5 text-[22px] font-semibold tracking-[-0.015em] text-ink">
              当前账号无权访问该页面
            </h1>
          </div>
        </div>

        <p class="mt-4 text-sm leading-relaxed text-ink-secondary">
          目标页面需要对应的工作台角色权限。如需开通场馆商家权限，可在个人中心提交入驻申请；如需平台治理权限，请联系系统管理员授权。
        </p>

        <div class="mt-5 space-y-2.5 rounded-card border border-border-subtle bg-surface-subtle p-4 text-xs">
          <div v-if="attemptedPath" class="flex items-center justify-between gap-3">
            <span class="text-ink-muted shrink-0">受限路径</span>
            <span class="font-mono-code text-ink truncate" :title="attemptedPath">{{ attemptedPath }}</span>
          </div>
          <div class="flex items-center justify-between gap-3">
            <span class="text-ink-muted shrink-0">当前角色</span>
            <div v-if="roles.length > 0" class="flex flex-wrap justify-end gap-1.5">
              <StatusBadge
                v-for="role in roles"
                :key="role"
                :spec="ROLE_CODE_SPEC[role]"
                compact
              />
            </div>
            <span v-else class="text-ink-secondary">未登录访客</span>
          </div>
        </div>

        <div class="mt-6 flex items-center gap-3">
          <AppButton variant="primary" size="md" @click="goHome">
            {{ authStore.isAuthenticated ? '返回消费端首页' : '前往登录' }}
          </AppButton>
          <AppButton v-if="hasMerchant" variant="secondary" size="md" @click="router.replace('/merchant')">
            进入商家工作台
          </AppButton>
          <AppButton v-if="hasAdmin" variant="secondary" size="md" @click="router.replace('/admin')">
            进入平台管理台
          </AppButton>
          <AppButton v-if="!hasMerchant && !hasAdmin && authStore.isAuthenticated" variant="secondary" size="md" @click="router.replace('/profile')">
            前往个人中心
          </AppButton>
        </div>
      </section>
    </main>
  </div>
</template>
